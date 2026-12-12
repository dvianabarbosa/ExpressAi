package com.expressai.external.ai;

import com.expressai.application.port.out.ImageGenerationGateway;
import com.expressai.application.port.out.UsageMeter;
import com.expressai.application.spend.AiCredential;
import com.expressai.application.spend.AiCredentials;
import com.expressai.application.spend.SpendFeature;
import com.expressai.application.spend.UsageRecord;
import com.expressai.domain.enums.AiProvider;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Adapter against Gemini's image-generation API for every Instagram Lab image kind: an abstract
 *  decorative background behind a template's own copy (the legacy path), a fully composed poster
 *  the model lays out itself, or an in-place edit of an already-rendered slide.
 *
 *  <p>Never generates the post's content itself — {@link
 *  com.expressai.application.port.out.InstagramCreativeGateway} owns that. This gateway only
 *  paints pixels a template lays out separately (or, for DESIGN/EDIT, composes the whole artboard
 *  itself), so every prompt is anchored by a guardrail regardless of what the caller supplies:
 *  no invented text beyond what is explicitly quoted, no people, no photorealistic products. */
@Component
public class GeminiImageGenerationGateway implements ImageGenerationGateway {

  private static final Logger log = LoggerFactory.getLogger(GeminiImageGenerationGateway.class);

  private static final String GENERATE_PATH = "/v1beta/models/{model}:generateContent";

  /** Every DECORATIVE prompt starts here. The model may steer mood and palette, never content
   *  class: text inside a generated image is the typo risk the artboards exist to avoid, and a
   *  photorealistic dish is a product claim the business never made. */
  static final String GUARDRAIL_PREFIX =
      "Abstract decorative background illustration in a flat, modern editorial style. "
          + "Strictly no text, no letters, no words, no numbers, no logos, no watermarks, "
          + "no people, no faces, no hands, no photorealistic food, dishes, drinks or "
          + "products of any kind — shapes, textures, patterns and scenery only. "
          + "Soft composition with quiet areas; suitable as a background.";

  /** Every DESIGN prompt starts here. Unlike DECORATIVE, exact quoted strings are welcome — the
   *  model is composing the whole poster, copy included — but nothing beyond those strings.
   *  Framed as a scroll-stopping marketing campaign, and the design vocabulary is deliberately
   *  spelled out: told "typography, shapes and color only", the model dutifully produced flat
   *  one-color cards a template already does better. Stylized UI vignettes, icon systems and
   *  layered depth are what earn AI mode its keep — only people and photoreal products stay
   *  banned. */
  static final String DESIGN_GUARDRAIL_PREFIX =
      "High-impact Instagram marketing poster for a real business campaign — the polish of an "
          + "agency-made social ad, striking enough to stop the scroll and be shared. Build a "
          + "rich, layered composition: bold display typography with a clear hierarchy, and "
          + "where the design direction calls for them, stylized flat UI vignettes (chat "
          + "bubbles, calendar cards, phone frames, checkmarks, badges), simple line icons, "
          + "overlapping geometric or organic shapes, subtle gradients and generous whitespace. "
          + "Strictly no invented text beyond what is explicitly quoted below, no people, no "
          + "faces, no hands, no photorealistic food, dishes, drinks or products of any kind.";

  /** Appended wherever exact copy is rendered. The copy is usually Spanish, and the failure mode
   *  this fences is real: image models drop accents, "fix" ¿¡ pairs and respell ñ words, which
   *  reads as illiterate on a business's own feed. */
  static final String TEXT_FIDELITY =
      "The quoted strings may be in Spanish or another language: reproduce each one letter for "
          + "letter with every accent, diacritic, ñ and punctuation mark (¿ ¡) exactly as "
          + "written — never translate, respell or \"correct\" them.";

  private final RestClient geminiRestClient;
  private final String model;
  /** The plain text+vision model the proofread runs on — reading text off an image is a vision
   *  task, not an image generation, and the text tier is cheaper and better at it. */
  private final String visionModel;
  private final ObjectMapper mapper;
  private UsageMeter usageMeter = UsageMeter.NOOP;
  /** Starts as the platform key given to the constructor; production wires the account-aware
   *  {@link AiCredentials} through {@link #setCredentials}. */
  private AiCredentials credentials;

  public GeminiImageGenerationGateway(
      RestClient geminiRestClient,
      @Value("${expressai.instagram-lab.image-model:gemini-2.5-flash-image}") String model,
      // gemini-3.6-flash: gemini-2.5-flash was retired for new users (404 "no longer available",
      // prod 2026-08-28) — the proofread fail-open meant every verification silently skipped.
      @Value("${expressai.instagram-lab.vision-model:gemini-3.6-flash}") String visionModel,
      @Value("${expressai.instagram-lab.gemini-api-key:}") String apiKey,
      ObjectMapper mapper) {
    this.geminiRestClient = geminiRestClient;
    this.model = model;
    this.visionModel = visionModel;
    this.credentials = AiCredentials.platformOnly(apiKey);
    this.mapper = mapper;
  }

  @Autowired(required = false)
  public void setCredentials(AiCredentials credentials) {
    if (credentials != null) {
      this.credentials = credentials;
    }
  }

  /** Setter-injected so tests that build the gateway by hand keep metering off. */
  @Autowired(required = false)
  public void setUsageMeter(UsageMeter usageMeter) {
    this.usageMeter = usageMeter == null ? UsageMeter.NOOP : usageMeter;
  }

  @Override
  public GeneratedImage generate(ImageRequest request) {
    AiCredential credential = credentials.resolve(AiProvider.GEMINI);
    if (!hasKey(credential)) {
      throw new IllegalStateException("Gemini is not configured (GEMINI_API_KEY is empty)");
    }
    List<Map<String, Object>> parts = new ArrayList<>();
    List<InputImage> referenceImages = request.referenceImages();
    if (referenceImages != null) {
      for (InputImage reference : referenceImages) {
        parts.add(Map.of("inlineData", Map.of(
            "mimeType", reference.mimeType(),
            "data", Base64.getEncoder().encodeToString(reference.bytes()))));
      }
    }
    parts.add(Map.of("text", composePrompt(request)));

    Map<String, Object> body = Map.of(
        "contents", List.of(Map.of("parts", parts)),
        // TEXT alongside IMAGE deliberately: sibling image models 400 on an image-only modality
        // list, and nothing here can prove this one accepts it. Asking for both costs a handful
        // of commentary tokens we then ignore — firstImage() already walks past text parts —
        // whereas guessing wrong costs every generation.
        "generationConfig", Map.of(
            "responseModalities", List.of("TEXT", "IMAGE"),
            "imageConfig", Map.of("aspectRatio", "3:4")));

    GeminiResponse response;
    try {
      response = ProviderKeyErrors.call(AiProvider.GEMINI, credentials, credential,
          () -> geminiRestClient.post()
              .uri(GENERATE_PATH, model)
              .header("x-goog-api-key", credential.apiKey())
              .body(body)
              .retrieve()
              .body(GeminiResponse.class));
    } catch (RestClientException e) {
      throw new IllegalStateException("[Gemini] image generation failed: " + e.getMessage(), e);
    }
    // Billed per output image; the prompt tokens are a rounding error next to it.
    usageMeter.record(UsageRecord.units(SpendFeature.IMAGE, "gemini", model, 1)
        .paidBy(credential.paidBy()));
    return firstImage(response);
  }

  /** Proofreads a generated poster against the strings it must carry. Fail-open by the port's
   *  contract: any API error, unparseable answer or missing configuration returns the empty
   *  list, because a proofread that errors must never fail or delay a generation — the worst
   *  case is the pre-verification status quo, a poster whose spelling nobody checked. Strings
   *  the model names that are not in {@code expected} are dropped: the caller repairs from this
   *  list verbatim, so hallucinated entries must not reach the repair instruction. */
  @Override
  public List<String> misrenderedText(InputImage image, List<String> expected) {
    if (image == null || expected == null || expected.isEmpty()) {
      return List.of();
    }
    Map<String, Object> body = Map.of(
        "contents", List.of(Map.of("parts", List.of(
            Map.of("inlineData", Map.of(
                "mimeType", image.mimeType(),
                "data", Base64.getEncoder().encodeToString(image.bytes()))),
            Map.of("text", proofreadPrompt(expected))))),
        "generationConfig", Map.of("responseMimeType", "application/json"));
    try {
      // Part of the generation that already passed the gate, so it is never refused half way.
      AiCredential credential = credentials.resolveContinuing(AiProvider.GEMINI);
      if (!hasKey(credential)) {
        return List.of();
      }
      GeminiResponse response = ProviderKeyErrors.call(AiProvider.GEMINI, credentials, credential,
          () -> geminiRestClient.post()
              .uri(GENERATE_PATH, visionModel)
              .header("x-goog-api-key", credential.apiKey())
              .body(body)
              .retrieve()
              .body(GeminiResponse.class));
      if (response != null && response.usageMetadata() != null) {
        usageMeter.record(UsageRecord.tokens(SpendFeature.IMAGE, "gemini", visionModel,
            response.usageMetadata().promptTokenCount(),
            response.usageMetadata().candidatesTokenCount(), 0, 0, 0)
            .paidBy(credential.paidBy()));
      }
      List<String> reported = mapper.readValue(firstText(response),
          new TypeReference<List<String>>() {});
      return reported.stream().filter(expected::contains).toList();
    } catch (Exception e) {
      log.warn("[Gemini] text proofread failed — skipping verification: {}", e.getMessage());
      return List.of();
    }
  }

  private static boolean hasKey(AiCredential credential) {
    return credential.apiKey() != null && !credential.apiKey().isBlank();
  }

  static String proofreadPrompt(List<String> expected) {
    return "Proofread this poster image. The following text strings must appear on it EXACTLY, "
        + "letter for letter, including every accent, diacritic, ñ and punctuation mark: "
        + quoteAll(expected)
        + ". Compare each string against what is actually rendered on the poster. Reply with "
        + "ONLY a JSON array of strings, copied verbatim from the list above, containing every "
        + "string that is missing from the poster or rendered with any misspelling, missing "
        + "letter, wrong letter or wrong accent. Reply [] if every string is rendered "
        + "correctly.";
  }

  private static String firstText(GeminiResponse response) {
    if (response != null && response.candidates() != null) {
      for (Candidate candidate : response.candidates()) {
        if (candidate.content() == null || candidate.content().parts() == null) {
          continue;
        }
        for (Part part : candidate.content().parts()) {
          if (part.text() != null && !part.text().isBlank()) {
            return part.text();
          }
        }
      }
    }
    throw new IllegalStateException("[Gemini] response carried no text");
  }

  static String composePrompt(ImageRequest request) {
    return switch (request.kind()) {
      case DECORATIVE -> composeDecorativePrompt(request);
      case DESIGN -> composeDesignPrompt(request);
      case EDIT -> composeEditPrompt(request);
    };
  }

  /** Byte-identical to the gateway's original (pre-generalization) prompt: only mood words and a
   *  palette ever varied it, and that must keep being true for every already-shipped caller. */
  private static String composeDecorativePrompt(ImageRequest request) {
    StringBuilder sb = new StringBuilder(GUARDRAIL_PREFIX);
    if (request.brief() != null && !request.brief().isBlank()) {
      sb.append("\nMood: ").append(request.brief().trim()).append('.');
    }
    if (request.paletteColors() != null && !request.paletteColors().isEmpty()) {
      sb.append("\nColour palette to harmonise with: ")
          .append(String.join(", ", request.paletteColors())).append('.');
    }
    return sb.toString();
  }

  private static String composeDesignPrompt(ImageRequest request) {
    StringBuilder sb = new StringBuilder(DESIGN_GUARDRAIL_PREFIX);
    sb.append("\nRender EXACTLY these text strings, letter for letter, and no other text: ")
        .append(quoteAll(request.exactText())).append('.');
    sb.append('\n').append(TEXT_FIDELITY);
    if (request.brief() != null && !request.brief().isBlank()) {
      sb.append("\nDesign direction: ").append(request.brief().trim()).append('.');
    }
    if (request.paletteColors() != null && !request.paletteColors().isEmpty()) {
      sb.append("\nColour palette to harmonise with: ")
          .append(String.join(", ", request.paletteColors())).append('.');
    }
    // The worker attaches the bot's logo and, on a carousel, the previous slide — but the model
    // is never told what they are, so the logo tended to be ignored or repainted. Named here,
    // conditionally on there being any: the same wording must not appear on a referenceless
    // call, where it would read as an instruction about images that do not exist.
    if (request.referenceImages() != null && !request.referenceImages().isEmpty()) {
      sb.append("\nThe attached reference images are the business's own logo and/or the "
          + "previous slide of this set: place the logo small and unaltered in a top corner, "
          + "and keep this poster stylistically consistent with the previous slide.");
    }
    sb.append("\n1080x1350 portrait social poster.");
    return sb.toString();
  }

  private static String composeEditPrompt(ImageRequest request) {
    StringBuilder sb = new StringBuilder("Edit the provided image.");
    if (request.editInstruction() != null && !request.editInstruction().isBlank()) {
      sb.append(' ').append(request.editInstruction().trim()).append('.');
    }
    if (request.exactText() != null && !request.exactText().isEmpty()) {
      sb.append(" Render EXACTLY these text strings, letter for letter, and no other text: ")
          .append(quoteAll(request.exactText())).append('.');
      sb.append(' ').append(TEXT_FIDELITY);
    }
    sb.append(" No invented text beyond what is quoted, no people, no photorealistic products —")
        .append(" keep everything else identical to the original image.");
    return sb.toString();
  }

  // Escapes embedded double quotes so a copy string carrying one (e.g. a headline like
  // Chef's "secret" recipe) cannot blur where one quoted string ends and the next begins in
  // the EXACT-strings list handed to the model.
  private static String quoteAll(List<String> strings) {
    return strings.stream()
        .map(s -> "\"" + s.replace("\"", "\\\"") + "\"")
        .collect(Collectors.joining(", "));
  }

  private static GeneratedImage firstImage(GeminiResponse response) {
    if (response != null && response.candidates() != null) {
      for (Candidate candidate : response.candidates()) {
        if (candidate.content() == null || candidate.content().parts() == null) {
          continue;
        }
        for (Part part : candidate.content().parts()) {
          if (part.inlineData() != null && part.inlineData().data() != null) {
            return new GeneratedImage(
                java.util.Base64.getDecoder().decode(part.inlineData().data()),
                part.inlineData().mimeType() == null ? "image/png" : part.inlineData().mimeType());
          }
        }
      }
    }
    throw new IllegalStateException("[Gemini] response carried no image");
  }

  // ── Wire-format records ─────────────────────────────────────────────────────

  @JsonIgnoreProperties(ignoreUnknown = true)
  record GeminiResponse(List<Candidate> candidates, UsageMetadata usageMetadata) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record UsageMetadata(long promptTokenCount, long candidatesTokenCount) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Candidate(Content content) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Content(List<Part> parts) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Part(InlineData inlineData, String text) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record InlineData(String mimeType, String data) {}
}
