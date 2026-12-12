package com.expressai.external.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.ImageGenerationGateway.GeneratedImage;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.expressai.application.port.out.ImageGenerationGateway.ImageRequest;
import com.expressai.application.port.out.ImageGenerationGateway.InputImage;
import com.expressai.application.port.out.ImageGenerationGateway.Kind;
import java.util.Base64;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class GeminiImageGenerationGatewayTest {

  private static final String URI =
      "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-image:generateContent";

  private RestTemplate restTemplate;
  private MockRestServiceServer server;
  private GeminiImageGenerationGateway gateway;

  @BeforeEach
  void setUp() {
    restTemplate = new RestTemplate();
    server = MockRestServiceServer.bindTo(restTemplate).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://generativelanguage.googleapis.com")
        .requestFactory(restTemplate.getRequestFactory())
        .build();
    gateway = new GeminiImageGenerationGateway(
        client, "gemini-2.5-flash-image", "gemini-2.5-flash", "test-key", new ObjectMapper());
  }
  @Test
  void anOwnerAttributedImageUsesTheOwnersKeyAsAHeaderAndRecordsTheOwnerAsPayer() {
    RecordingCredentials credentials = RecordingCredentials.withOwnerKey();
    gateway.setCredentials(credentials);
    List<com.expressai.domain.enums.PaidBy> paidBy = new java.util.ArrayList<>();
    gateway.setUsageMeter(usage -> paidBy.add(usage.paidBy()));
    server.expect(requestTo(URI))
        .andExpect(header("x-goog-api-key", RecordingCredentials.OWNER_KEY))
        .andRespond(withSuccess(inlineImagePayload(), MediaType.APPLICATION_JSON));

    try (var scope = com.expressai.application.spend.SpendAttribution.forBot("b1")) {
      gateway.generate(ImageRequest.decorative("warm", List.of()));
    }

    server.verify();
    assertThat(paidBy).containsExactly(com.expressai.domain.enums.PaidBy.OWNER);
  }

  @Test
  void aRejectedOwnerKeyIsMarkedFailingAndNeverRetriedOnThePlatformKey() {
    RecordingCredentials credentials = RecordingCredentials.withOwnerKey();
    gateway.setCredentials(credentials);
    server.expect(org.springframework.test.web.client.ExpectedCount.once(), requestTo(URI))
        .andExpect(header("x-goog-api-key", RecordingCredentials.OWNER_KEY))
        .andRespond(withStatus(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\":{\"status\":\"INVALID_ARGUMENT\",\"reason\":\"API_KEY_INVALID\"}}"));

    try (var scope = com.expressai.application.spend.SpendAttribution.forBot("b1")) {
      assertThatThrownBy(() -> gateway.generate(ImageRequest.decorative("warm", List.of())))
          .isInstanceOf(com.expressai.application.spend.AiKeyUnavailableException.class);
    }

    server.verify();
    assertThat(credentials.failures)
        .containsExactly(com.expressai.domain.enums.AiKeyFailureReason.INVALID_KEY);
  }

  @Test
  void aUsedAllowanceRefusesTheImageBeforeAnyRequest() {
    RecordingCredentials credentials = RecordingCredentials.platformOnly();
    credentials.refuse = true;
    gateway.setCredentials(credentials);

    assertThatThrownBy(() -> gateway.generate(ImageRequest.decorative("warm", List.of())))
        .isInstanceOf(com.expressai.application.spend.SpendCapReachedException.class);

    server.verify();
  }



  private static String inlineImagePayload() {
    String base64 = Base64.getEncoder().encodeToString(new byte[] {1, 2, 3});
    return """
        {"candidates":[{"content":{"parts":[
          {"text":"here you go"},
          {"inlineData":{"mimeType":"image/png","data":"%s"}}]}}]}
        """.formatted(base64);
  }

  private static String textOnlyPayload() {
    return """
        {"candidates":[{"content":{"parts":[{"text":"sorry, no image"}]}}]}
        """;
  }

  private static final String VISION_URI =
      "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent";

  private static String proofreadPayload(String jsonArray) {
    return "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\""
        + jsonArray.replace("\"", "\\\"") + "\"}]}}]}";
  }

  @Test
  void misrenderedTextReportsTheCorruptedSubsetFromTheVisionModel() {
    server.expect(requestTo(VISION_URI))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("x-goog-api-key", "test-key"))
        // The proofread asks for JSON back, and only ever the strings from the list —
        // including one the model names that is NOT in the list, which must be dropped: the
        // caller repairs from this answer verbatim.
        .andExpect(content().string(Matchers.containsString("Proofread")))
        .andRespond(withSuccess(
            proofreadPayload("[\"sincroniza tu agenda\", \"hallucinated extra\"]"),
            MediaType.APPLICATION_JSON));

    List<String> bad = gateway.misrenderedText(
        new InputImage(new byte[] {1, 2, 3}, "image/png"),
        List.of("Reserva desde el chat", "sincroniza tu agenda"));

    assertEquals(List.of("sincroniza tu agenda"), bad);
    server.verify();
  }

  @Test
  void misrenderedTextIsFailOpenOnApiErrorsAndUnparseableAnswers() {
    // A proofread that errors must never fail or delay a generation — empty means "nothing to
    // fix", the pre-verification status quo.
    server.expect(requestTo(VISION_URI))
        .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
    assertEquals(List.of(), gateway.misrenderedText(
        new InputImage(new byte[] {1}, "image/png"), List.of("Reserva ya")));

    server.reset();
    server.expect(requestTo(VISION_URI))
        .andRespond(withSuccess(proofreadPayload("not json at all"),
            MediaType.APPLICATION_JSON));
    assertEquals(List.of(), gateway.misrenderedText(
        new InputImage(new byte[] {1}, "image/png"), List.of("Reserva ya")));
  }

  @Test
  void misrenderedTextSkipsTheCallEntirelyWithNothingToCheck() {
    // No expectation registered on the server: a call would fail the test.
    assertEquals(List.of(), gateway.misrenderedText(
        new InputImage(new byte[] {1}, "image/png"), List.of()));
    server.verify();
  }

  @Test
  void composedPromptAlwaysCarriesTheGuardrailPrefix() {
    String prompt = GeminiImageGenerationGateway.composePrompt(
        ImageRequest.decorative("warm terracotta kitchen textures", List.of("#9a3412", "#fff7ed")));
    assertTrue(prompt.contains("no text"));
    assertTrue(prompt.contains("no people"));
    assertTrue(prompt.contains("photorealistic")); // the prohibition names it
    assertTrue(prompt.contains("warm terracotta kitchen textures"));
    assertTrue(prompt.contains("#9a3412"));
  }

  @Test
  void decorativeCompositionIsUnchangedFromTheLegacyPrompt() {
    String prompt = GeminiImageGenerationGateway.composePrompt(
        ImageRequest.decorative("warm textures", List.of("#9a3412")));
    assertTrue(prompt.startsWith(GeminiImageGenerationGateway.GUARDRAIL_PREFIX));
    assertTrue(prompt.contains("warm textures"));
  }

  @Test
  void designCompositionCarriesExactTextAndGuardrails() {
    String prompt = GeminiImageGenerationGateway.composePrompt(new ImageRequest(
        Kind.DESIGN, List.of("Automatiza tu WhatsApp", "Desde 29€/mes"),
        "bold typographic poster, signal green on near-black", null,
        List.of("#25D366", "#09090b"), List.of()));
    assertTrue(prompt.contains("EXACTLY"));
    assertTrue(prompt.contains("Automatiza tu WhatsApp"));
    assertTrue(prompt.contains("Desde 29€/mes"));
    assertTrue(prompt.contains("no other text"));
    assertTrue(prompt.contains("no people"));
    assertTrue(prompt.contains("1080x1350"));
  }

  @Test
  void designCompositionIsFramedAsAMarketingCampaignAndDefendsTheCopysSpelling() {
    String prompt = GeminiImageGenerationGateway.composePrompt(new ImageRequest(
        Kind.DESIGN, List.of("Automatiza tu WhatsApp"),
        "bold typographic poster", null, List.of(), List.of()));
    // The ambition is stated, not implied: without it the model plays it safe and turns out
    // flyers rather than posts anyone shares.
    assertTrue(prompt.contains("Instagram marketing poster"));
    assertTrue(prompt.contains("stop the scroll"));
    // The design vocabulary is spelled out — "typography, shapes and color only" got exactly
    // that: flat one-color cards. UI vignettes and icons are the invited richness.
    assertTrue(prompt.contains("chat bubbles"));
    assertTrue(prompt.contains("icons"));
    // The copy is usually Spanish; dropped accents and "corrected" ñ words read as illiterate
    // on a business's own feed.
    assertTrue(prompt.contains(GeminiImageGenerationGateway.TEXT_FIDELITY));
  }

  @Test
  void designCompositionExplainsReferenceImagesOnlyWhenTheyExist() {
    // The worker attaches the logo and the previous slide, but the prompt never said what they
    // were — so the logo was ignored or repainted. Named only when present: on a referenceless
    // call the sentence would describe images that do not exist.
    ImageRequest withRefs = new ImageRequest(
        Kind.DESIGN, List.of("Reserva ya"), "split hero", null, List.of(),
        List.of(new InputImage(new byte[] {1}, "image/png")));
    assertTrue(GeminiImageGenerationGateway.composePrompt(withRefs).contains("logo"));

    ImageRequest withoutRefs = new ImageRequest(
        Kind.DESIGN, List.of("Reserva ya"), "split hero", null, List.of(), List.of());
    assertFalse(GeminiImageGenerationGateway.composePrompt(withoutRefs).contains("logo"));
  }

  @Test
  void editCompositionDefendsTheCopysSpellingOnlyWhenItRendersText() {
    String withText = GeminiImageGenerationGateway.composePrompt(new ImageRequest(
        Kind.EDIT, List.of("Nuevo titular"), null, "change the headline",
        List.of(), List.of()));
    assertTrue(withText.contains(GeminiImageGenerationGateway.TEXT_FIDELITY));
    String withoutText = GeminiImageGenerationGateway.composePrompt(new ImageRequest(
        Kind.EDIT, List.of(), null, "brighten the background", List.of(), List.of()));
    assertFalse(withoutText.contains(GeminiImageGenerationGateway.TEXT_FIDELITY));
  }

  @Test
  void designCompositionEscapesEmbeddedDoubleQuotesInCopy() {
    // Finding 4: an unescaped embedded quote in a headline would blur where one quoted string
    // ends and the next begins in the EXACT-strings list — e.g. "Chef's "secret" recipe",
    // "Desde 29€/mes" reads as three strings, not two.
    String prompt = GeminiImageGenerationGateway.composePrompt(new ImageRequest(
        Kind.DESIGN, List.of("Chef's \"secret\" recipe", "Desde 29€/mes"),
        "bold typographic poster", null, List.of(), List.of()));
    assertTrue(prompt.contains("\"Chef's \\\"secret\\\" recipe\", \"Desde 29€/mes\""));
  }

  @Test
  void editCompositionCarriesTheInstructionAndKeepsTheRest() {
    String prompt = GeminiImageGenerationGateway.composePrompt(new ImageRequest(
        Kind.EDIT, List.of("Nuevo titular"), null,
        "change the headline text to EXACTLY \"Nuevo titular\"",
        List.of(), List.of()));
    assertTrue(prompt.contains("Edit the provided image"));
    assertTrue(prompt.contains("Nuevo titular"));
    assertTrue(prompt.contains("keep everything else identical"));
  }

  @Test
  void generateParsesInlineImageData() {
    server.expect(requestTo(URI))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("x-goog-api-key", "test-key"))
        .andExpect(content().string(Matchers.containsString("\"aspectRatio\":\"3:4\"")))
        // Both modalities: an image-only list is what sibling image models 400 on.
        .andExpect(content().string(
            Matchers.containsString("\"responseModalities\":[\"TEXT\",\"IMAGE\"]")))
        .andRespond(withSuccess(inlineImagePayload(), MediaType.APPLICATION_JSON));

    GeneratedImage image =
        gateway.generate(ImageRequest.decorative("olive branches", List.of("#25D366")));

    assertEquals("image/png", image.mimeType());
    assertArrayEquals(new byte[] {1, 2, 3}, image.bytes());
    server.verify();
  }

  @Test
  void referenceImagesRideAsInlineDataPartsBeforeTheText() {
    server.expect(requestTo(URI))
        .andExpect(request -> {
          String body = ((MockClientHttpRequest) request).getBodyAsString();
          int firstInlineData = body.indexOf("\"inlineData\"");
          int secondInlineData = body.indexOf("\"inlineData\"", firstInlineData + 1);
          int textPart = body.indexOf("\"text\"");
          assertTrue(firstInlineData >= 0, "expected an inlineData part: " + body);
          assertTrue(secondInlineData > firstInlineData, "expected a second inlineData part: " + body);
          assertTrue(textPart > secondInlineData, "expected the text part to come last: " + body);
        })
        .andRespond(withSuccess(inlineImagePayload(), MediaType.APPLICATION_JSON));

    gateway.generate(new ImageRequest(
        Kind.EDIT, List.of(), null, "brighten the sky", List.of(),
        List.of(
            new InputImage(new byte[] {9, 9}, "image/png"),
            new InputImage(new byte[] {8, 8}, "image/jpeg"))));

    server.verify();
  }

  @Test
  void aResponseWithoutAnImageThrows() {
    server.expect(requestTo(URI))
        .andRespond(withSuccess(textOnlyPayload(), MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> gateway.generate(ImageRequest.decorative("olive branches", List.of())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("image");
  }

  @Test
  void apiErrorsBecomeIllegalStateException() {
    server.expect(requestTo(URI))
        .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

    assertThatThrownBy(() -> gateway.generate(ImageRequest.decorative("olive branches", List.of())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Gemini");
  }

  @Test
  void anEmptyApiKeyFailsFastWithoutCallingTheNetwork() {
    RestClient client = RestClient.builder()
        .baseUrl("https://generativelanguage.googleapis.com")
        .requestFactory(restTemplate.getRequestFactory())
        .build();
    GeminiImageGenerationGateway unconfigured =
        new GeminiImageGenerationGateway(
            client, "gemini-2.5-flash-image", "gemini-2.5-flash", "", new ObjectMapper());

    assertThatThrownBy(() -> unconfigured.generate(ImageRequest.decorative("olive branches", List.of())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("GEMINI_API_KEY");

    server.verify(); // no request was ever enqueued/expected, so verify trivially passes
  }
}
