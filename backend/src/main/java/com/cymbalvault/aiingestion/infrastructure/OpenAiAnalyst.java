package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.application.CymbalAnalyst;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.aiingestion.infrastructure.Briefing.Answer;
import com.cymbalvault.aiingestion.infrastructure.Briefing.Grouping;
import com.openai.client.OpenAIClient;
import com.openai.core.RequestOptions;
import com.openai.errors.OpenAIInvalidDataException;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;

/** OpenAI, through its official SDK. See also {@link OpenAiTranscriber}. */
class OpenAiAnalyst implements CymbalAnalyst, DisposableBean {

  private static final Logger log = LoggerFactory.getLogger(OpenAiAnalyst.class);

  /** Photos wait for this before anything else can begin. */
  private static final Duration SOON = Duration.ofMinutes(1);

  private final AiProperties properties;
  private final OpenAIClient client;

  OpenAiAnalyst(AiProperties properties) {
    // Together well below the lease of the outbox, which does the patient retrying.
    this.properties = properties;
    this.client = properties.hasKey() ? OpenAi.connect(properties, Duration.ofMinutes(4)) : null;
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
            Briefing.request(material.language()),
            RequestOptions.none())
        .toAnalysis();
  }

  @Override
  public List<SuggestedGroup> group(List<SourceFile> photos, String note, OwnerLanguage language) {
    return answer(
            Grouping.class,
            Briefing.GROUPING_INSTRUCTIONS,
            photos,
            Briefing.groupingTexts(note),
            Briefing.groupingRequest(language),
            RequestOptions.none())
        .toGroups();
  }

  @Override
  public Upright upright(SourceFile first, SourceFile second) {
    return answer(
        Upright.class,
        Briefing.ORIENTATION_INSTRUCTIONS,
        List.of(first, second),
        List.of(),
        Briefing.ORIENTATION_REQUEST,
        RequestOptions.builder().timeout(SOON).build());
  }

  private <T> T answer(
      Class<T> shape,
      String instructions,
      List<SourceFile> files,
      List<String> texts,
      String request,
      RequestOptions options) {
    if (client == null) {
      throw new AnalysisImpossibleException("Scanning is not set up");
    }
    StructuredResponse<T> response =
        OpenAi.call(() ->
            client
                .responses()
                .create(request(shape, instructions, files, texts, request), options));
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
