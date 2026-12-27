package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.application.CymbalAnalyst;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.aiingestion.infrastructure.Briefing.Answer;
import com.cymbalvault.aiingestion.infrastructure.Briefing.Grouping;
import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.errors.BadRequestException;
import com.openai.errors.NotFoundException;
import com.openai.errors.OpenAIInvalidDataException;
import com.openai.errors.PermissionDeniedException;
import com.openai.errors.RateLimitException;
import com.openai.errors.UnauthorizedException;
import com.openai.errors.UnprocessableEntityException;
import com.openai.models.Reasoning;
import com.openai.models.ReasoningEffort;
import com.openai.models.responses.Response.IncompleteDetails;
import com.openai.models.responses.ResponseCreateParams;
import com.openai.models.responses.ResponseInputFile;
import com.openai.models.responses.ResponseInputImage;
import com.openai.models.responses.ResponseInputItem;
import com.openai.models.responses.ResponseInputText;
import com.openai.models.responses.ResponseStatus;
import com.openai.models.responses.StructuredResponse;
import com.openai.models.responses.StructuredResponseCreateParams;
import com.openai.models.responses.StructuredResponseOutputMessage;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;

/** OpenAI, through its official SDK. The only class that knows this provider. */
class OpenAiAnalyst implements CymbalAnalyst, DisposableBean {

  private static final Logger log = LoggerFactory.getLogger(OpenAiAnalyst.class);

  /** They share status 429 with "too many requests", but waiting does not help. */
  private static final Set<String> NO_CREDIT =
      Set.of(
          "insufficient_quota",
          "credit_balance_exhausted",
          "organization_spend_limit_exceeded",
          "project_spend_limit_exceeded",
          "api_key_spend_limit_exceeded",
          "organization_usage_limit_exceeded");

  private final AiProperties properties;
  private final OpenAIClient client;

  OpenAiAnalyst(AiProperties properties) {
    this.properties = properties;
    this.client = properties.hasKey() ? connect(properties) : null;
  }

  private static OpenAIClient connect(AiProperties properties) {
    // Together well below the lease of the outbox, which does the patient retrying.
    var builder =
        OpenAIOkHttpClient.builder()
            .apiKey(properties.apiKey().strip())
            .timeout(Duration.ofMinutes(4))
            .maxRetries(1);
    if (properties.url() != null) {
      builder.baseUrl(properties.url().toString());
    }
    return builder.build();
  }

  @Override
  public boolean available() {
    return client != null;
  }

  @Override
  public String name() {
    return "OpenAI";
  }

  @Override
  public Analysis analyze(Material material) {
    return answer(
            Answer.class,
            Briefing.INSTRUCTIONS,
            material.files(),
            Briefing.texts(material),
            Briefing.request(material.language()))
        .toAnalysis();
  }

  @Override
  public List<SuggestedGroup> group(List<SourceFile> photos, OwnerLanguage language) {
    return answer(
            Grouping.class,
            Briefing.GROUPING_INSTRUCTIONS,
            photos,
            List.of(),
            Briefing.groupingRequest(language))
        .toGroups();
  }

  private <T> T answer(
      Class<T> shape,
      String instructions,
      List<SourceFile> files,
      List<String> texts,
      String request) {
    if (client == null) {
      throw new AnalysisImpossibleException("Scanning is not set up");
    }
    StructuredResponse<T> response = ask(request(shape, instructions, files, texts, request));
    try {
      List<StructuredResponseOutputMessage.Content<T>> content =
          response.output().orElse(List.of()).stream()
              .flatMap(item -> item.message().stream())
              .flatMap(message -> message.content().stream())
              .flatMap(List::stream)
              .toList();
      if (content.stream().anyMatch(part -> part.refusal().isPresent()) || filtered(response)) {
        throw new AnalysisImpossibleException("OpenAI declined to analyze these files");
      }
      if (!ResponseStatus.COMPLETED.equals(response.status().orElse(null))) {
        log.warn("Analysis ended without a usable answer: {}", response.status().orElse(null));
        throw unusable();
      }
      return content.stream()
          .flatMap(part -> part.outputText().stream())
          .reduce((_, last) -> last)
          .orElseThrow(OpenAiAnalyst::unusable);
    } catch (OpenAIInvalidDataException exception) {
      log.warn("Analysis could not be read", exception);
      throw unusable();
    }
  }

  private static boolean filtered(StructuredResponse<?> response) {
    return response
        .incompleteDetails()
        .flatMap(IncompleteDetails::reason)
        .filter(IncompleteDetails.Reason.CONTENT_FILTER::equals)
        .isPresent();
  }

  private static AnalysisImpossibleException unusable() {
    return new AnalysisImpossibleException("The analysis gave no usable answer. Try it again");
  }

  /** Only failures that waiting can fix leave this method as they are. */
  private <T> StructuredResponse<T> ask(StructuredResponseCreateParams<T> request) {
    try {
      return client.responses().create(request);
    } catch (UnauthorizedException | PermissionDeniedException exception) {
      log.warn("OpenAI refused the API key: {}", exception.getMessage());
      throw new AnalysisImpossibleException(
          "OpenAI did not accept the API key. Check the setup of the vault");
    } catch (RateLimitException exception) {
      if (NO_CREDIT.contains(exception.code().orElse(""))
          || NO_CREDIT.contains(exception.type().orElse(""))) {
        log.warn("OpenAI reports a billing problem: {}", exception.getMessage());
        throw new AnalysisImpossibleException(
            "The account with OpenAI has no credit left or reached its limit. Check it at OpenAI");
      }
      throw exception;
    } catch (BadRequestException | NotFoundException | UnprocessableEntityException exception) {
      log.warn("OpenAI rejected the request: {}", exception.getMessage());
      throw new AnalysisImpossibleException(
          "OpenAI could not work with this request. The log of the vault says why");
    }
  }

  private <T> StructuredResponseCreateParams<T> request(
      Class<T> shape,
      String instructions,
      List<SourceFile> files,
      List<String> texts,
      String request) {
    var message = ResponseInputItem.Message.builder().role(ResponseInputItem.Message.Role.USER);
    int number = 1;
    for (SourceFile file : files) {
      message.addContent(text(Briefing.heading(number++, file)));
      String data =
          "data:"
              + file.contentType()
              + ";base64,"
              + Base64.getEncoder().encodeToString(file.content());
      if (file.contentType().equals("application/pdf")) {
        message.addContent(
            ResponseInputFile.builder().filename(file.fileName()).fileData(data).build());
      } else {
        message.addContent(
            ResponseInputImage.builder()
                .detail(ResponseInputImage.Detail.HIGH)
                .imageUrl(data)
                .build());
      }
    }
    for (String text : texts) {
      message.addContent(text(text));
    }
    message.addContent(text(request));
    return ResponseCreateParams.builder()
        .model(properties.model())
        .instructions(instructions)
        .input(
            ResponseCreateParams.Input.ofResponse(
                List.of(ResponseInputItem.ofMessage(message.build()))))
        .reasoning(Reasoning.builder().effort(ReasoningEffort.MEDIUM).build())
        .maxOutputTokens(16_000L)
        // Nothing has to be looked up later, so OpenAI need not keep the answer.
        .store(false)
        .text(shape)
        .build();
  }

  private static ResponseInputText text(String text) {
    return ResponseInputText.builder().text(text).build();
  }

  @Override
  public void destroy() {
    if (client != null) {
      client.close();
    }
  }
}
