package com.cymbalvault.aiingestion.infrastructure;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.RequestOptions;
import com.anthropic.errors.AnthropicInvalidDataException;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.ContentTooLargeException;
import com.anthropic.errors.NotFoundException;
import com.anthropic.errors.PaymentRequiredException;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaBase64ImageSource;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaRequestDocumentBlock;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaUserLocation;
import com.anthropic.models.beta.messages.BetaWebSearchResultBlock;
import com.anthropic.models.beta.messages.BetaWebSearchTool20260318;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.models.beta.messages.StructuredMessage;
import com.anthropic.models.beta.messages.StructuredMessageCreateParams;
import com.cymbalvault.aiingestion.application.CymbalAnalyst;
import com.cymbalvault.aiingestion.domain.Confidence;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.aiingestion.infrastructure.Briefing.Answer;
import com.cymbalvault.aiingestion.infrastructure.Briefing.Grouping;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;

/** Claude, through Anthropic's official SDK. The only class that knows this provider. */
class ClaudeAnalyst implements CymbalAnalyst, DisposableBean {

  private static final Logger log = LoggerFactory.getLogger(ClaudeAnalyst.class);

  /** Photos wait for this before anything else can begin. */
  private static final Duration SOON = Duration.ofMinutes(1);

  /** The owner may be waiting for it. */
  private static final Duration SEARCH = Duration.ofSeconds(90);

  private static final long MOST_SEARCHES = 6;

  /** Nobody waits for it. */
  private static final Duration PRICE_SEARCH = Duration.ofMinutes(3);

  private static final long MOST_PRICE_SEARCHES = 10;

  private final AiProperties properties;
  private final AnthropicClient client;

  ClaudeAnalyst(AiProperties properties) {
    this.properties = properties;
    this.client = properties.hasKey() ? connect(properties) : null;
  }

  private static AnthropicClient connect(AiProperties properties) {
    // Together well below the lease of the outbox, which does the patient retrying.
    var builder =
        AnthropicOkHttpClient.builder()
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
    return "Claude (Anthropic)";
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
        .map(Answer::toAnalysis)
        .orElseGet(() -> new Analysis(List.of(), 0));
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
        .map(Grouping::toGroups)
        .orElseGet(List::of);
  }

  @Override
  public Upright upright(SourceFile first, SourceFile second) {
    return answer(
            Upright.class,
            Briefing.ORIENTATION_INSTRUCTIONS,
            List.of(first, second),
            List.of(),
            Briefing.ORIENTATION_REQUEST,
            RequestOptions.builder().timeout(SOON).build())
        .orElseGet(() -> new Upright("", Side.NEITHER, Confidence.LOW));
  }

  @Override
  public NotedCymbal readNote(String cymbal, String note) {
    return answer(
            NotedCymbal.class,
            Briefing.NOTE_INSTRUCTIONS,
            List.of(),
            Briefing.noteTexts(cymbal, note),
            Briefing.NOTE_REQUEST,
            RequestOptions.builder().timeout(SOON).build())
        .orElseThrow(() ->
            new AnalysisImpossibleException("The analysis gave no usable answer. Try it again"));
  }

  @Override
  public WeightFindings searchWeight(String model) {
    List<String> results = new ArrayList<>();
    return search(
            WeightFindings.class,
            Briefing.WEIGHT_INSTRUCTIONS,
            Briefing.weightRequest(model),
            searchTool(MOST_SEARCHES).build(),
            SEARCH,
            results)
        .map(found -> Briefing.onlyFrom(results, found))
        .orElseGet(() -> new WeightFindings(List.of(), StatedThickness.UNKNOWN, ""));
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
    List<String> results = new ArrayList<>();
    return search(
            PriceFindings.class,
            instructions,
            request,
            searchTool(MOST_PRICE_SEARCHES)
                .userLocation(BetaUserLocation.builder().country("MX").build())
                .build(),
            PRICE_SEARCH,
            results)
        .map(found -> Briefing.onlyFrom(results, found))
        .orElseGet(() -> new PriceFindings(List.of()));
  }

  private static BetaWebSearchTool20260318.Builder searchTool(long mostSearches) {
    return BetaWebSearchTool20260318.builder()
        .maxUses(mostSearches)
        // Otherwise the results stay inside a program that Claude writes.
        .addAllowedCaller(BetaWebSearchTool20260318.AllowedCaller.DIRECT);
  }

  /**
   * @param results gets the pages that the search returned
   */
  private <T> Optional<T> search(
      Class<T> shape,
      String instructions,
      String question,
      BetaWebSearchTool20260318 tool,
      Duration timeout,
      List<String> results) {
    if (client == null) {
      throw new AnalysisImpossibleException("Scanning is not set up");
    }
    StructuredMessageCreateParams<T> request =
        request(shape, instructions, List.of(), List.of(), question).addTool(tool).build();
    RequestOptions options = RequestOptions.builder().timeout(timeout).build();
    StructuredMessage<T> response = ask(request, options);
    results.addAll(results(response));
    // Anthropic pauses long searches. Sending the unfinished answer back lets it go on.
    if (BetaStopReason.PAUSE_TURN.equals(response.stopReason().orElse(null))) {
      response = ask(request.toBuilder().addMessage(response.rawMessage()).build(), options);
      results.addAll(results(response));
    }
    return read(response);
  }

  private static List<String> results(StructuredMessage<?> response) {
    return response.content().stream()
        .flatMap(block -> block.webSearchToolResult().stream())
        .flatMap(result -> result.content().resultBlocks().stream())
        .flatMap(List::stream)
        .map(BetaWebSearchResultBlock::url)
        .toList();
  }

  private <T> Optional<T> answer(
      Class<T> shape,
      String instructions,
      List<SourceFile> files,
      List<String> texts,
      String request,
      RequestOptions options) {
    if (client == null) {
      throw new AnalysisImpossibleException("Scanning is not set up");
    }
    return read(ask(request(shape, instructions, files, texts, request).build(), options));
  }

  private static <T> Optional<T> read(StructuredMessage<T> response) {
    BetaStopReason stop = response.stopReason().orElse(null);
    if (BetaStopReason.REFUSAL.equals(stop)) {
      throw new AnalysisImpossibleException("Claude declined to analyze these files");
    }
    if (!BetaStopReason.END_TURN.equals(stop)) {
      log.warn("Analysis ended without a usable answer: {}", stop);
      throw new AnalysisImpossibleException("The analysis gave no usable answer. Try it again");
    }
    try {
      return response.content().stream()
          .flatMap(block -> block.text().stream())
          .reduce((_, last) -> last)
          .map(block -> block.text());
    } catch (AnthropicInvalidDataException exception) {
      log.warn("Analysis could not be read", exception);
      throw new AnalysisImpossibleException("The analysis gave no usable answer. Try it again");
    }
  }

  /** Only failures that waiting can fix leave this method as they are. */
  private <T> StructuredMessage<T> ask(
      StructuredMessageCreateParams<T> request, RequestOptions options) {
    try {
      return client.beta().messages().create(request, options);
    } catch (UnauthorizedException | PermissionDeniedException exception) {
      log.warn("Anthropic refused the API key: {}", exception.getMessage());
      throw new AnalysisImpossibleException(
          "Claude did not accept the API key. Check the setup of the vault");
    } catch (PaymentRequiredException exception) {
      log.warn("Anthropic reports a billing problem: {}", exception.getMessage());
      throw new AnalysisImpossibleException(
          "The account with Claude has a billing problem. Check it at Anthropic");
    } catch (BadRequestException | NotFoundException | ContentTooLargeException exception) {
      log.warn("Anthropic rejected the request: {}", exception.getMessage());
      throw new AnalysisImpossibleException(
          "Claude could not work with this request. The log of the vault says why");
    }
  }

  private <T> StructuredMessageCreateParams.Builder<T> request(
      Class<T> shape,
      String instructions,
      List<SourceFile> files,
      List<String> texts,
      String request) {
    List<BetaContentBlockParam> content = new ArrayList<>();
    int number = 1;
    for (SourceFile file : files) {
      content.add(BetaContentBlockParam.ofText(Briefing.heading(number++, file)));
      content.add(block(file));
    }
    for (String text : texts) {
      content.add(BetaContentBlockParam.ofText(text));
    }
    content.add(BetaContentBlockParam.ofText(request));
    return MessageCreateParams.builder()
        .model(properties.model())
        .maxTokens(16_000L)
        .system(instructions)
        .addUserMessageOfContentBlockParams(content)
        // If a safety filter stops the model by mistake, Anthropic lets another one answer.
        .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
        .fallbacksDefault()
        .outputConfig(shape, BetaOutputConfig.Effort.MEDIUM);
  }

  private static BetaContentBlockParam block(SourceFile file) {
    String data = Base64.getEncoder().encodeToString(file.content());
    if (file.contentType().equals("application/pdf")) {
      return BetaContentBlockParam.ofDocument(
          BetaRequestDocumentBlock.builder().base64Source(data).title(file.fileName()).build());
    }
    return BetaContentBlockParam.ofImage(
        BetaBase64ImageSource.builder()
            .data(data)
            .mediaType(BetaBase64ImageSource.MediaType.of(file.contentType()))
            .build());
  }

  @Override
  public void destroy() {
    if (client != null) {
      client.close();
    }
  }
}
