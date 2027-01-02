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
import com.openai.models.responses.ResponseIncludable;
import com.openai.models.responses.ResponseInputFile;
import com.openai.models.responses.ResponseInputImage;
import com.openai.models.responses.ResponseInputItem;
import com.openai.models.responses.ResponseInputText;
import com.openai.models.responses.ResponseStatus;
import com.openai.models.responses.StructuredResponse;
import com.openai.models.responses.StructuredResponseCreateParams;
import com.openai.models.responses.StructuredResponseOutputMessage;
import com.openai.models.responses.WebSearchTool;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;

/** OpenAI, through its official SDK. See also {@link OpenAiTranscriber}. */
class OpenAiAnalyst implements CymbalAnalyst, DisposableBean {

  private static final Logger log = LoggerFactory.getLogger(OpenAiAnalyst.class);

  /** Photos wait for this before anything else can begin. */
  private static final Duration SOON = Duration.ofMinutes(1);

  /** The owner may be waiting for it. */
  private static final Duration SEARCH = Duration.ofSeconds(90);

  private static final long MOST_SEARCHES = 6;

  /** Nobody waits for it. */
  private static final Duration PRICE_SEARCH = Duration.ofMinutes(3);

  private static final long MOST_PRICE_SEARCHES = 10;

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

  @Override
  public NotedCymbal readNote(String cymbal, String note) {
    return answer(
        NotedCymbal.class,
        Briefing.NOTE_INSTRUCTIONS,
        List.of(),
        Briefing.noteTexts(cymbal, note),
        Briefing.NOTE_REQUEST,
        RequestOptions.builder().timeout(SOON).build());
  }

  @Override
  public WeightFindings searchWeight(String model) {
    StructuredResponse<WeightFindings> response =
        search(
            WeightFindings.class,
            Briefing.WEIGHT_INSTRUCTIONS,
            Briefing.weightRequest(model),
            WebSearchTool.builder().type(WebSearchTool.Type.WEB_SEARCH).build(),
            MOST_SEARCHES,
            SEARCH);
    return Briefing.onlyFrom(results(response), read(response));
  }

  @Override
  public PriceFindings searchPrices(String model) {
    return prices(Briefing.PRICE_INSTRUCTIONS, Briefing.priceRequest(model));
  }

  @Override
  public PriceFindings searchNewPrices(String model) {
    return prices(Briefing.NEW_PRICE_INSTRUCTIONS, Briefing.newPriceRequest(model));
  }

  private PriceFindings prices(String instructions, String request) {
    StructuredResponse<PriceFindings> response =
        search(
            PriceFindings.class,
            instructions,
            request,
            WebSearchTool.builder()
                .type(WebSearchTool.Type.WEB_SEARCH)
                .userLocation(
                    WebSearchTool.UserLocation.builder()
                        .type(WebSearchTool.UserLocation.Type.APPROXIMATE)
                        .country("MX")
                        .build())
                .build(),
            MOST_PRICE_SEARCHES,
            PRICE_SEARCH);
    return Briefing.onlyFrom(results(response), read(response));
  }

  private <T> StructuredResponse<T> search(
      Class<T> shape,
      String instructions,
      String request,
      WebSearchTool tool,
      long mostSearches,
      Duration timeout) {
    if (client == null) {
      throw new AnalysisImpossibleException("Scanning is not set up");
    }
    return send(
        request(shape, instructions, List.of(), List.of(), request)
            .addTool(tool)
            .maxToolCalls(mostSearches)
            .addInclude(ResponseIncludable.WEB_SEARCH_CALL_ACTION_SOURCES)
            .build(),
        RequestOptions.builder().timeout(timeout).build());
  }

  /** The pages that the search returned or opened. */
  private static List<String> results(StructuredResponse<?> response) {
    return response.output().orElse(List.of()).stream()
        .flatMap(item -> item.webSearchCall().stream())
        .flatMap(call -> call.action().stream())
        .flatMap(action ->
            Stream.concat(
                action.search().stream()
                    .flatMap(search -> search.sources().stream())
                    .flatMap(List::stream)
                    .flatMap(source -> source.url().stream()),
                action.openPage().stream().flatMap(opened -> opened.url().stream())))
        .toList();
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
    return read(send(request(shape, instructions, files, texts, request).build(), options));
  }

  private <T> StructuredResponse<T> send(
      StructuredResponseCreateParams<T> request, RequestOptions options) {
    return OpenAi.call(() -> client.responses().create(request, options));
  }

  private static <T> T read(StructuredResponse<T> response) {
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

  private <T> StructuredResponseCreateParams.Builder<T> request(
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
        .text(shape);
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
