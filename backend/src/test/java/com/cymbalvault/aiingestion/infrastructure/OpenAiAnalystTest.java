package com.cymbalvault.aiingestion.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.aiingestion.application.CymbalAnalyst;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.AnalysisImpossibleException;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.Material;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.Side;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.SourceFile;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.StatedThickness;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.StatedWeight;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.SuggestedGroup;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.Suggestion;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.Upright;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.WeightFindings;
import com.cymbalvault.aiingestion.domain.Confidence;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.aiingestion.domain.ProposedField;
import com.cymbalvault.aiingestion.infrastructure.AiProperties.Provider;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The real SDK against a stand-in for the service. */
class OpenAiAnalystTest {

  private static final Material MATERIAL =
      new Material(
          "Lovely crash, no cracks",
          null,
          List.of(
              new SourceFile("bell.jpg", false, "image/webp", new byte[] {1, 2, 3}),
              new SourceFile("receipt.pdf", true, "application/pdf", new byte[] {4, 5, 6})),
          null,
          OwnerLanguage.ENGLISH);

  private AiServiceStub service;
  private OpenAiAnalyst analyst;

  @BeforeEach
  void start() throws IOException {
    service = new AiServiceStub();
    analyst =
        new OpenAiAnalyst(
            new AiProperties(Provider.OPENAI, "key", null, null, URI.create(service.address())));
  }

  @AfterEach
  void stop() {
    analyst.destroy();
    service.stop();
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", " ", "change-me"})
  void isNotAvailableWithoutARealKey(String key) {
    OpenAiAnalyst unset =
        new OpenAiAnalyst(new AiProperties(Provider.OPENAI, key, null, null, null));
    assertThat(unset.available()).isFalse();
    assertThatThrownBy(() -> unset.analyze(MATERIAL))
        .isInstanceOf(AnalysisImpossibleException.class);
  }

  @Test
  void sendsNumberedFilesAndReadsTheFindings() {
    service.answer =
        """
        {"findings":[{"field":"PRODUCT_LINE","value":"2002","confidence":"HIGH","file":1,
        "evidence":"The bell reads 2002"}],"mainPhoto":1}
        """;
    assertThat(analyst.analyze(MATERIAL).suggestions())
        .containsExactly(
            new Suggestion(
                ProposedField.PRODUCT_LINE, "2002", Confidence.HIGH, 1, "The bell reads 2002"));

    assertThat(service.authorization).isEqualTo("Bearer key");
    JsonNode request = JsonMapper.shared().readTree(service.requests.getFirst());
    assertThat(request.path("model").asString()).isEqualTo("gpt-6.3-astra");
    assertThat(request.path("store").asBoolean(true)).isFalse();
    assertThat(request.path("instructions").asString()).contains("mainPhoto", "DIAMETER_INCHES");
    JsonNode content = request.path("input").path(0).path("content");
    assertThat(content.path(0).path("text").asString()).startsWith("File 1, photo");
    assertThat(content.path(1).path("image_url").asString())
        .isEqualTo("data:image/webp;base64,AQID");
    assertThat(content.path(1).path("detail").asString()).isEqualTo("high");
    assertThat(content.path(2).path("text").asString()).startsWith("File 2, evidence");
    assertThat(content.path(3).path("filename").asString()).isEqualTo("receipt.pdf");
    assertThat(content.path(3).path("file_data").asString())
        .isEqualTo("data:application/pdf;base64,BAUG");
    assertThat(content.path(4).path("text").asString()).contains("Lovely crash");
    JsonNode format = request.path("text").path("format");
    assertThat(format.path("strict").asBoolean(false)).isTrue();
    assertThat(format.toString()).contains("ADVERTISED_CONDITION", "HIGH", "mainPhoto");
  }

  @Test
  void namesTheBestPhoto() {
    service.answer = "{\"findings\":[],\"mainPhoto\":1}";
    assertThat(analyst.analyze(MATERIAL).mainPhoto()).isEqualTo(1);
  }

  @ParameterizedTest
  @ValueSource(strings = {"insufficient_quota", "project_spend_limit_exceeded"})
  void doesNotWaitForMissingCredit(String code) {
    service.status = 429;
    service.errorCode = code;
    assertThatThrownBy(() -> analyst.analyze(MATERIAL))
        .isInstanceOf(AnalysisImpossibleException.class)
        .hasMessageContaining("no credit left");
  }

  @ParameterizedTest
  @CsvSource({
    "401, did not accept the API key",
    "403, did not accept the API key",
    "404, could not work with this request",
    "400, could not work with this request"
  })
  void explainsFailuresThatWaitingCannotFix(int status, String message) {
    service.status = status;
    assertThatThrownBy(() -> analyst.analyze(MATERIAL))
        .isInstanceOf(AnalysisImpossibleException.class)
        .hasMessageContaining(message);
  }

  @ParameterizedTest
  @ValueSource(ints = {429, 500, 503})
  void leavesPassingFailuresToTheOutbox(int status) {
    service.status = status;
    assertThatThrownBy(() -> analyst.analyze(MATERIAL))
        .isNotInstanceOf(AnalysisImpossibleException.class);
  }

  @Test
  void neverReadsAnUnfinishedAnswer() {
    service.responseStatus = "incomplete";
    service.incompleteReason = "max_output_tokens";
    service.answer = "{\"findings\":[{\"field\":\"PRI";
    assertThatThrownBy(() -> analyst.analyze(MATERIAL))
        .isInstanceOf(AnalysisImpossibleException.class)
        .hasMessageContaining("no usable answer");
  }

  @Test
  void saysWhenOpenAiDeclines() {
    service.answer = null;
    assertThatThrownBy(() -> analyst.analyze(MATERIAL))
        .isInstanceOf(AnalysisImpossibleException.class)
        .hasMessageContaining("declined");
    service.reset();
    service.responseStatus = "incomplete";
    service.incompleteReason = "content_filter";
    assertThatThrownBy(() -> analyst.analyze(MATERIAL)).hasMessageContaining("declined");
  }

  @Test
  void brokenAnswerIsReported() {
    service.answer = "Sorry, I would rather chat.";
    assertThatThrownBy(() -> analyst.analyze(MATERIAL))
        .isInstanceOf(AnalysisImpossibleException.class)
        .hasMessageContaining("no usable answer");
  }

  @Test
  void asksForTheLanguageOfTheOwner() {
    service.answer = "{\"findings\":[],\"mainPhoto\":0}";
    analyst.analyze(MATERIAL);
    analyst.analyze(new Material("Buen estado", null, List.of(), null, OwnerLanguage.SPANISH));
    assertThat(service.requests.getFirst()).doesNotContain("in Spanish");
    assertThat(service.requests.getLast()).contains("in Spanish");
  }

  @Test
  void sortsPhotosIntoCymbals() {
    service.answer =
        """
        {"groups":[{"files":[1,3],"confidence":"HIGH","evidence":"Same stain"},
          {"files":[2],"confidence":"LOW","evidence":"Another logo"}]}
        """;
    SourceFile photo = new SourceFile("a.jpg", false, "image/webp", new byte[] {1});
    assertThat(analyst.group(List.of(photo, photo, photo), "Son dos", OwnerLanguage.SPANISH))
        .containsExactly(
            new SuggestedGroup(List.of(1, 3), Confidence.HIGH, "Same stain"),
            new SuggestedGroup(List.of(2), Confidence.LOW, "Another logo"));
    assertThat(service.requests.getFirst())
        .contains("Son dos", "one physical cymbal", "File 3, photo of the cymbal", "in Spanish")
        .doesNotContain("CONDITION_GRADE");
  }

  @Test
  void tellsWhichPictureIsTheRightWayUp() {
    String found = "{\"marking\":\"PAISTE\",\"picture\":\"SECOND\",\"confidence\":\"HIGH\"}";
    service.upright = _ -> found;
    SourceFile photo = new SourceFile("photo.jpg", false, "image/jpeg", new byte[] {1});
    assertThat(analyst.upright(photo, photo))
        .isEqualTo(new Upright("PAISTE", Side.SECOND, Confidence.HIGH));
    assertThat(service.orientations.getFirst()).contains("turned by 180 degrees", "NEITHER");
  }

  @Test
  void passesOnWhatTheOwnerSaidAboutTheWholeUpload() {
    service.answer = "{\"findings\":[],\"mainPhoto\":0}";
    analyst.analyze(
        new Material(null, "All from the seventies", List.of(), null, OwnerLanguage.ENGLISH));
    assertThat(service.requests.getFirst())
        .contains("about the whole upload:\\nAll from the seventies");
  }

  @Test
  void keepsOnlyWeightsFromPagesThatTheSearchReturned() {
    service.pages = List.of("https://www.maker.test/crash-18/?utm_source=x", "https://shop.test/a");
    service.weights =
        """
        {"weights":[{"grams":1480,"url":"https://maker.test/crash-18"},
          {"grams":1481,"url":"https://www.maker.test/crash-18/"},
          {"grams":1500,"url":"https://invented.test/crash"},
          {"grams":0,"url":"https://shop.test/a"}],
         "thickness":"MEDIUM","alloy":"B8"}
        """;
    assertThat(analyst.searchWeight("Paiste 2002 Crash, 18 inches, crash"))
        .isEqualTo(
            new WeightFindings(
                List.of(new StatedWeight(1480, "https://maker.test/crash-18")),
                StatedThickness.MEDIUM,
                "B8"));
    assertThat(service.searches.getFirst())
        .contains("Paiste 2002 Crash, 18 inches", "\"type\":\"web_search\"");
    assertThat(service.searches.getFirst())
        .contains("web_search_call.action.sources", "\"max_tool_calls\":6");
  }

  @Test
  void searchesThePricesInMexicoAndKeepsOnlyPagesThatWereFound() {
    service.pages = List.of("https://market.test/list");
    service.prices =
        """
        {"prices":[
          {"title":"Ride 20 usado","url":"https://market.test/list","price":2000,"currency":"MXN",
           "used":true,"condition":"GOOD","sameModel":true},
          {"title":"Otro ride 20","url":"https://www.market.test/list/","price":2300,"currency":"MXN",
           "used":true,"condition":"UNKNOWN","sameModel":false},
          {"title":"Made up","url":"https://invented.test/ride","price":1,"currency":"MXN",
           "used":true,"condition":"GOOD","sameModel":true}]}
        """;
    assertThat(analyst.searchPrices("Zildjian ZBT Ride, 20 inches, ride").prices())
        .extracting(CymbalAnalyst.FoundPrice::title)
        .containsExactly("Ride 20 usado", "Otro ride 20");
    assertThat(service.priceSearches.getFirst())
        .contains("Zildjian ZBT Ride, 20 inches", "\"country\":\"MX\"");
  }
}
