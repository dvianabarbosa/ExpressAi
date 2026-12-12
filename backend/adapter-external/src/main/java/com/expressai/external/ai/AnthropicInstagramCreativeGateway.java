package com.expressai.external.ai;

import com.expressai.application.port.out.InstagramCreativeGateway;
import com.expressai.application.port.out.UsageMeter;
import com.expressai.application.spend.AiCredential;
import com.expressai.application.spend.AiCredentials;
import com.expressai.application.spend.SpendFeature;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.instagram.CarouselBrief;
import com.expressai.domain.instagram.CreativeBrief;
import com.expressai.domain.instagram.CreativeBriefValidator;
import com.expressai.domain.instagram.InstagramTemplate;
import com.expressai.domain.instagram.InstagramTemplates;
import com.expressai.domain.instagram.TemplateField;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Adapter against Anthropic's Messages API that writes one Instagram post's copy from what the
 *  bot knows.
 *
 *  <p>Uses {@code claude-opus-5} specifically — the chat model ({@code claude-sonnet-5},
 *  {@link AnthropicAiGateway}) is tuned for cheap, fast, per-message WhatsApp traffic; here the
 *  output is a published post, so quality outranks latency. {@code output_config.format} pins the
 *  response to a JSON schema built from {@link InstagramTemplates} — the model can only name a
 *  platform-authored template and fill its slots, never emit markup — so the first {@code text}
 *  block is guaranteed to be bare, parseable JSON.
 *
 *  <p>Adaptive thinking is the default on {@code claude-opus-5} when the {@code thinking} field is
 *  omitted entirely, so this adapter never sends one: the older {@code budget_tokens} form is
 *  rejected outright (400) on this model, unlike on the Sonnet chat tier. */
@Component
public class AnthropicInstagramCreativeGateway implements InstagramCreativeGateway {

  private static final Logger log = LoggerFactory.getLogger(AnthropicInstagramCreativeGateway.class);

  private static final String MESSAGES_PATH = "/v1/messages";
  /** Response budget. Adaptive thinking spends from this same budget on {@code claude-opus-5},
   *  and a 10-slide AI-design deck with per-slide art direction and scene_text is a long JSON —
   *  2048 was truncating responses mid-string once the briefs grew real. 16384 is the
   *  recommended non-streaming ceiling; only tokens actually generated are billed. */
  private static final int MAX_TOKENS = 16384;

  /** The JSON schema constraining the model's output, built once from {@link InstagramTemplates}
   *  so a new template added there needs no change here for the {@code template_key}/{@code
   *  palette} enums. Field {@code maxLength}s are the UNION of every template's declared max for
   *  that field name — JSON Schema cannot express "this field's limit depends on template_key",
   *  so the tighter, per-template ceiling is {@link CreativeBriefValidator}'s job on the parsed
   *  response, not this schema's. */
  private static final Map<String, Object> OUTPUT_CONFIG_PRESETS = buildOutputConfig(false);
  private static final Map<String, Object> OUTPUT_CONFIG_WITH_BRAND = buildOutputConfig(true);

  /** Same idea as {@link #OUTPUT_CONFIG_PRESETS}/{@link #OUTPUT_CONFIG_WITH_BRAND}, but for the
   *  carousel deck shape: an array of slides instead of one flat set of fields. */
  private static final Map<String, Object> CAROUSEL_OUTPUT_CONFIG_PRESETS =
      buildCarouselOutputConfig(false);
  private static final Map<String, Object> CAROUSEL_OUTPUT_CONFIG_WITH_BRAND =
      buildCarouselOutputConfig(true);

  /** Third schema/prompt pair: the AI-design shape. Unlike the two above, the slide object has
   *  no {@code template_key} at all — every slide is {@link InstagramTemplates#AI_DESIGN}, the
   *  one and only choice, so it is set directly when mapping the wire (see {@link
   *  #callAiDesign}) rather than offered as an enum. */
  private static final String AI_DESIGN_TEMPLATE_KEY = "ai-design";
  private static final Map<String, Object> AI_DESIGN_OUTPUT_CONFIG_PRESETS =
      buildAiDesignOutputConfig(false);
  private static final Map<String, Object> AI_DESIGN_OUTPUT_CONFIG_WITH_BRAND =
      buildAiDesignOutputConfig(true);

  private final RestClient client;
  private final String model;
  private UsageMeter usageMeter = UsageMeter.NOOP;
  private AiCredentials credentials = AiCredentials.platformOnly("");

  /** Setter-injected so tests that build the gateway by hand keep metering off. */
  @Autowired(required = false)
  public void setUsageMeter(UsageMeter usageMeter) {
    this.usageMeter = usageMeter == null ? UsageMeter.NOOP : usageMeter;
  }

  @Autowired(required = false)
  public void setCredentials(AiCredentials credentials) {
    this.credentials = credentials == null ? AiCredentials.platformOnly("") : credentials;
  }

  /** One gated Lab completion on the account's key (or the platform's), metered with who paid. */
  private AnthropicResponse sendAndMeter(Map<String, Object> body) {
    AiCredential credential = credentials.resolve(AiProvider.ANTHROPIC);
    AnthropicResponse response = ProviderKeyErrors.call(AiProvider.ANTHROPIC, credentials,
        credential, () -> client.post()
            .uri(MESSAGES_PATH)
            .header("x-api-key", credential.apiKey())
            .body(body)
            .retrieve()
            .body(AnthropicResponse.class));
    if (response != null) {
      var usage = AnthropicUsage.of(response.usage(), SpendFeature.INSTAGRAM_LAB, model);
      if (usage != null) {
        usageMeter.record(usage.paidBy(credential.paidBy()));
      }
    }
    return response;
  }
  private final ObjectMapper mapper;

  public AnthropicInstagramCreativeGateway(
      // The Lab's own client, not the chat gateway's: same host, longer read timeout — a brief
      // at this max_tokens can legitimately outrun the 60s that suits per-message traffic.
      RestClient instagramLabAnthropicRestClient,
      @Value("${expressai.instagram-lab.model:claude-opus-5}") String model,
      ObjectMapper mapper) {
    this.client = instagramLabAnthropicRestClient;
    this.model = model;
    this.mapper = mapper;
  }

  @Override
  public CreativeBrief generate(BriefRequest request) {
    Objects.requireNonNull(request, "request");
    List<Map<String, Object>> messages = new ArrayList<>();
    messages.add(userTurn(buildPrompt(request)));

    Parsed first = call(messages, request.brandPaletteAvailable());
    List<String> violations = CreativeBriefValidator.violations(first.brief());
    if (violations.isEmpty()) {
      log.info("[instagram-lab] creative brief generated template={} retried=false",
          first.brief().templateKey());
      return first.brief();
    }

    // One retry, carrying the violations back verbatim as a second user turn — they are
    // human-readable precisely so the model can act on them directly.
    messages.add(Map.of("role", "assistant", "content", first.rawJson()));
    messages.add(userTurn(buildRetryPrompt(violations)));
    Parsed second = call(messages, request.brandPaletteAvailable());
    List<String> retryViolations = CreativeBriefValidator.violations(second.brief());
    if (!retryViolations.isEmpty()) {
      throw new IllegalStateException(
          "Creative brief failed the template contract twice: " + retryViolations);
    }
    log.info("[instagram-lab] creative brief generated template={} retried=true",
        second.brief().templateKey());
    return second.brief();
  }

  @Override
  public CarouselBrief generateCarousel(BriefRequest request) {
    Objects.requireNonNull(request, "request");
    List<Map<String, Object>> messages = new ArrayList<>();
    messages.add(userTurn(buildCarouselPrompt(request)));

    ParsedCarousel first = callCarousel(messages, request.brandPaletteAvailable());
    List<String> violations = CreativeBriefValidator.carouselViolations(
        first.brief(), CreativeBriefValidator.MIN_GENERATED_SLIDES);
    if (violations.isEmpty()) {
      log.info("[instagram-lab] carousel brief generated slides={} retried=false",
          first.brief().slides().size());
      return first.brief();
    }

    // One retry, carrying the violations back verbatim as a second user turn — they are
    // human-readable precisely so the model can act on them directly.
    messages.add(Map.of("role", "assistant", "content", first.rawJson()));
    messages.add(userTurn(buildRetryPrompt(violations)));
    ParsedCarousel second = callCarousel(messages, request.brandPaletteAvailable());
    List<String> retryViolations = CreativeBriefValidator.carouselViolations(
        second.brief(), CreativeBriefValidator.MIN_GENERATED_SLIDES);
    if (!retryViolations.isEmpty()) {
      throw new IllegalStateException(
          "Carousel brief failed the deck contract twice: " + retryViolations);
    }
    log.info("[instagram-lab] carousel brief generated slides={} retried=true",
        second.brief().slides().size());
    return second.brief();
  }

  @Override
  public CarouselBrief generateAiDesign(BriefRequest request, boolean carousel) {
    Objects.requireNonNull(request, "request");
    int minSlides = carousel ? 2 : 1;
    int maxSlides = carousel ? CreativeBriefValidator.MAX_SLIDES : 1;
    List<Map<String, Object>> messages = new ArrayList<>();
    messages.add(userTurn(buildAiDesignPrompt(request, carousel)));

    ParsedCarousel first = callAiDesign(messages, request.brandPaletteAvailable());
    List<String> violations =
        CreativeBriefValidator.aiViolations(first.brief(), minSlides, maxSlides);
    if (violations.isEmpty()) {
      log.info("[instagram-lab] ai-design brief generated slides={} retried=false",
          first.brief().slides().size());
      return first.brief();
    }

    // One retry, carrying the violations back verbatim as a second user turn — they are
    // human-readable precisely so the model can act on them directly.
    messages.add(Map.of("role", "assistant", "content", first.rawJson()));
    messages.add(userTurn(buildRetryPrompt(violations)));
    ParsedCarousel second = callAiDesign(messages, request.brandPaletteAvailable());
    List<String> retryViolations =
        CreativeBriefValidator.aiViolations(second.brief(), minSlides, maxSlides);
    if (!retryViolations.isEmpty()) {
      throw new IllegalStateException(
          "AI design brief failed the template contract twice: " + retryViolations);
    }
    log.info("[instagram-lab] ai-design brief generated slides={} retried=true",
        second.brief().slides().size());
    return second.brief();
  }

  // ── Request/response plumbing ───────────────────────────────────────────────

  private Parsed call(List<Map<String, Object>> messages, boolean brandAvailable) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("model", model);
    body.put("max_tokens", MAX_TOKENS);
    body.put("messages", messages);
    body.put("output_config", brandAvailable ? OUTPUT_CONFIG_WITH_BRAND : OUTPUT_CONFIG_PRESETS);
    // No "thinking" key — see the class javadoc.

    AnthropicResponse response = sendAndMeter(body);

    String text = firstText(response);
    CreativeBriefWire wire;
    try {
      wire = mapper.readValue(text, CreativeBriefWire.class);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(
          "Creative brief response was not valid JSON: " + e.getMessage(), e);
    }
    CreativeBrief brief = new CreativeBrief(
        wire.templateKey(), wire.palette(), fieldsOf(wire), wire.caption(), wire.hashtags());
    return new Parsed(brief, text);
  }

  private static Map<String, String> fieldsOf(CreativeBriefWire wire) {
    // Flat wire fields are collected into the brief's field map, but only when present — an
    // empty/absent field (e.g. "price" on a template that doesn't use it) must NOT become a map
    // entry, or CreativeBriefValidator would reject it as "not part of this template".
    Map<String, String> fields = new LinkedHashMap<>();
    putIfPresent(fields, "headline", wire.headline());
    putIfPresent(fields, "body", wire.body());
    putIfPresent(fields, "price", wire.price());
    putIfPresent(fields, "image_brief", wire.imageBrief());
    return fields;
  }

  // Trimmed before storing: stray model whitespace would otherwise (a) desync the frontend's
  // trimmed change-detection from this backend's exact string comparison — in a narrow case
  // silently discarding a retouch — and (b) waste field-length budget for no visible gain.
  private static void putIfPresent(Map<String, String> fields, String key, String value) {
    if (value != null && !value.isBlank()) {
      fields.put(key, value.trim());
    }
  }

  /** The wire's scene_text lines, trimmed and newline-joined into the one string the slide's
   *  field map holds — {@code InstagramSlideRenderSupport.exactTextOf} fans it back out per
   *  line. Null when the model wrote none, so no empty field is stored. */
  private static String joinSceneText(List<String> lines) {
    if (lines == null) {
      return null;
    }
    List<String> kept = lines.stream()
        .filter(line -> line != null && !line.isBlank())
        .map(String::trim)
        .toList();
    return kept.isEmpty() ? null : String.join("\n", kept);
  }

  private ParsedCarousel callCarousel(List<Map<String, Object>> messages, boolean brandAvailable) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("model", model);
    body.put("max_tokens", MAX_TOKENS);
    body.put("messages", messages);
    body.put("output_config", brandAvailable
        ? CAROUSEL_OUTPUT_CONFIG_WITH_BRAND : CAROUSEL_OUTPUT_CONFIG_PRESETS);
    // No "thinking" key — see the class javadoc.

    AnthropicResponse response = sendAndMeter(body);

    String text = firstText(response);
    CarouselWire wire;
    try {
      wire = mapper.readValue(text, CarouselWire.class);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(
          "Carousel brief response was not valid JSON: " + e.getMessage(), e);
    }
    List<CarouselBrief.SlideCopy> slides = wire.slides().stream().map(s -> {
      Map<String, String> fields = new LinkedHashMap<>();
      putIfPresent(fields, "headline", s.headline());
      putIfPresent(fields, "body", s.body());
      putIfPresent(fields, "price", s.price());
      putIfPresent(fields, "image_brief", s.imageBrief());
      return new CarouselBrief.SlideCopy(s.templateKey(), fields);
    }).toList();
    CarouselBrief brief = new CarouselBrief(wire.palette(), slides, wire.caption(), wire.hashtags());
    return new ParsedCarousel(brief, text);
  }

  private ParsedCarousel callAiDesign(List<Map<String, Object>> messages, boolean brandAvailable) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("model", model);
    body.put("max_tokens", MAX_TOKENS);
    body.put("messages", messages);
    body.put("output_config", brandAvailable
        ? AI_DESIGN_OUTPUT_CONFIG_WITH_BRAND : AI_DESIGN_OUTPUT_CONFIG_PRESETS);
    // No "thinking" key — see the class javadoc.

    AnthropicResponse response = sendAndMeter(body);

    String text = firstText(response);
    AiDesignWire wire;
    try {
      wire = mapper.readValue(text, AiDesignWire.class);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(
          "AI design brief response was not valid JSON: " + e.getMessage(), e);
    }
    List<CarouselBrief.SlideCopy> slides = wire.slides().stream().map(s -> {
      Map<String, String> fields = new LinkedHashMap<>();
      putIfPresent(fields, "headline", s.headline());
      putIfPresent(fields, "body", s.body());
      putIfPresent(fields, "price", s.price());
      putIfPresent(fields, "design_brief", s.designBrief());
      putIfPresent(fields, "scene_text", joinSceneText(s.sceneText()));
      // The schema carries no template_key for an ai-design slide — there is only one
      // choice — so it is set here directly rather than trusted from the wire.
      return new CarouselBrief.SlideCopy(AI_DESIGN_TEMPLATE_KEY, fields);
    }).toList();
    CarouselBrief brief = new CarouselBrief(wire.palette(), slides, wire.caption(), wire.hashtags());
    return new ParsedCarousel(brief, text);
  }

  private static String firstText(AnthropicResponse response) {
    // Named before the JSON parser trips over the truncated tail: "was expecting closing quote
    // at column 2015" points at the parser; the actual fault is the response budget.
    if (response != null && "max_tokens".equals(response.stopReason())) {
      throw new IllegalStateException(
          "the model's response was cut off at the max_tokens ceiling before the brief was "
              + "complete — retry, and if it repeats, raise MAX_TOKENS");
    }
    if (response != null && response.content() != null) {
      for (Block block : response.content()) {
        if ("text".equals(block.type()) && block.text() != null) {
          return block.text();
        }
      }
    }
    throw new IllegalStateException("Anthropic response had no text content block");
  }

  private static Map<String, Object> userTurn(String content) {
    return Map.of("role", "user", "content", content);
  }

  // ── Prompt building ──────────────────────────────────────────────────────────

  static String buildPrompt(BriefRequest request) {
    StringBuilder sb = new StringBuilder();
    sb.append("Write the copy for one Instagram post for a WhatsApp business bot, in ")
        .append(request.language()).append(".\n\n");
    appendBotContext(sb, request);
    sb.append("\nAVAILABLE TEMPLATES — choose exactly one template_key and a palette it ")
        .append("supports:\n");
    appendTemplateCatalog(sb, InstagramTemplates.generationSingles());
    sb.append("\nReturn only the fields the chosen template declares — leave the others empty. ")
        .append("Write a caption and up to ")
        .append(CreativeBriefValidator.MAX_HASHTAGS).append(" hashtags.\n");
    appendStayGrounded(sb);
    return sb.toString();
  }

  /** {@code buildCarouselPrompt}, testable: reuses {@link #appendBotContext} for the shared
   *  bot/personality/note/today/recent-styles/brand/recent-headlines half, then diverges into the
   *  carousel deck contract and the carousel-only template catalogue, then shares {@link
   *  #appendStayGrounded} with the single-post prompt. */
  static String buildCarouselPrompt(BriefRequest request) {
    StringBuilder sb = new StringBuilder();
    sb.append("Write the copy for one Instagram carousel post for a WhatsApp business bot, in ")
        .append(request.language()).append(".\n\n");
    appendBotContext(sb, request);
    if (request.contactChannel() != null && !request.contactChannel().isBlank()) {
      sb.append("CONTACT: ").append(request.contactChannel()).append('\n');
    }
    sb.append("\nThis post is a CAROUSEL — an ordered deck of ")
        .append(CreativeBriefValidator.MIN_GENERATED_SLIDES).append(" to ")
        .append(CreativeBriefValidator.MAX_SLIDES).append(" slides the reader swipes through.\n")
        .append("Structure: slide 1 is always carousel-cover and sells the swipe; the middle ")
        .append("slides are carousel-item, ONE idea each (one dish, one step, one tip); ")
        .append("optionally end with a single carousel-cta closing slide that tells the reader ")
        .append("how to order or get in touch, using only contact channels named in the ")
        .append("material above.\n")
        .append("Do not number the slides in the copy — page numbers are drawn automatically.\n");
    sb.append("\nSLIDE TEMPLATES — every slide uses one of these; one palette for the whole ")
        .append("deck:\n");
    appendTemplateCatalog(sb, InstagramTemplates.generationCarousel());
    appendStayGrounded(sb);
    return sb.toString();
  }

  /** The AI-design shape: unlike {@link #buildPrompt}/{@link #buildCarouselPrompt}, no template
   *  catalogue is offered at all — every slide is {@link InstagramTemplates#AI_DESIGN}, so
   *  {@code design_brief} replaces the fixed artboard as a composition instruction handed to an
   *  image model. Still shares {@link #appendBotContext}/{@link #appendStayGrounded} with the
   *  other two prompts. {@code carousel} states the deck-vs-single shape in prose, matching
   *  {@link #buildCarouselPrompt}'s deck contract. */
  static String buildAiDesignPrompt(BriefRequest request, boolean carousel) {
    StringBuilder sb = new StringBuilder();
    sb.append("Write the copy for one Instagram ")
        .append(carousel ? "carousel post" : "post")
        .append(" for a WhatsApp business bot, in ")
        .append(request.language()).append(".\n\n");
    appendBotContext(sb, request);
    if (request.contactChannel() != null && !request.contactChannel().isBlank()) {
      sb.append("CONTACT: ").append(request.contactChannel()).append('\n');
    }
    if (carousel) {
      // 2, not MIN_GENERATED_SLIDES (3) — that constant is the template-carousel path's floor;
      // generateAiDesign enforces 2 for an AI carousel, and the quoted minimum must match what
      // is actually enforced or a compliant 2-slide deck gets rejected as a lie.
      sb.append("\nThis post is a CAROUSEL — an ordered deck of 2 to ")
          .append(CreativeBriefValidator.MAX_SLIDES).append(" slides the reader swipes ")
          .append("through, one idea per slide. Do not number the slides in the copy — page ")
          .append("numbers are drawn automatically.\n");
    } else {
      sb.append("\nThis post is a SINGLE post, not a carousel — the response must contain ")
          .append("EXACTLY ONE slide.\n");
    }
    sb.append("\nEvery slide uses the ai-design template. Write design_brief as a concrete ")
        .append("ART DIRECTION for a premium 1080x1350 marketing poster, 20-45 words: name a ")
        .append("layout archetype (split hero with a UI vignette, checklist card, headline left ")
        .append("with mockup right, big stat, before/after) and specify composition, colour ")
        .append("treatment and where each piece of text sits. Think agency-grade social ")
        .append("campaign, not a plain flat card.\n");
    sb.append("scene_text (optional, up to 5 lines, each under 40 characters) is small ")
        .append("supporting micro-copy rendered inside the design's vignettes — a two-line chat ")
        .append("exchange, a calendar or day label, a badge, a button caption. Write it in the ")
        .append("same language as the copy, ground it in the material above like every other ")
        .append("field, and say in design_brief where each line goes. The copy fields plus ")
        .append("scene_text are the ONLY text that will exist in the image.\n");
    if (request.designNote() != null && !request.designNote().isBlank()) {
      sb.append("OWNER DESIGN DIRECTION (the owner's own visual steer — every slide's ")
          .append("design_brief must follow it): ").append(request.designNote()).append('\n');
    }
    sb.append("Return a caption and up to ").append(CreativeBriefValidator.MAX_HASHTAGS)
        .append(" hashtags.\n");
    appendStayGrounded(sb);
    return sb.toString();
  }

  /** The BOT/PERSONALITY/OWNER NOTE/TODAY/RECENT LOOKS/brand-availability/RECENT HEADLINES block
   *  shared verbatim by {@link #buildPrompt} and {@link #buildCarouselPrompt}. */
  private static void appendBotContext(StringBuilder sb, BriefRequest request) {
    sb.append("BOT: ").append(request.botName()).append('\n');
    sb.append("PERSONALITY: ").append(request.personality()).append('\n');
    if (request.ownerNote() != null && !request.ownerNote().isBlank()) {
      sb.append("OWNER NOTE (what today's post should emphasise): ")
          .append(request.ownerNote()).append('\n');
    }
    sb.append("TODAY: ").append(request.todayContext()).append('\n');
    // Only ever present on a note-less generation — the worker loads it so the model can find
    // its own angle in the business's material instead of writing a generic post.
    if (request.businessMaterial() != null && !request.businessMaterial().isBlank()) {
      sb.append("BUSINESS MATERIAL (the business's own documents and enabled services):\n")
          .append(request.businessMaterial()).append('\n');
      sb.append("There is no owner note today. Pick ONE concrete, specific angle from the ")
          .append("business material or personality above — a product, a service, a policy, or ")
          .append("a feature customers may not know about — and build the whole post around it. ")
          .append("Prefer an angle that does not appear in RECENT HEADLINES.\n");
    }
    if (request.recentStyles() != null && !request.recentStyles().isEmpty()) {
      sb.append("RECENT LOOKS (template/palette of the latest posts) — prefer a DIFFERENT ")
          .append("combination today unless the content clearly demands a repeat:\n");
      for (String style : request.recentStyles()) {
        sb.append("- ").append(style).append("\n");
      }
    }
    if (request.brandPaletteAvailable()) {
      sb.append("The palette \"brand\" renders the business's own configured colours and is ")
          .append("available on every template — a strong default for brand consistency.\n");
    }
    if (request.recentHeadlines() != null && !request.recentHeadlines().isEmpty()) {
      sb.append("RECENT HEADLINES (do not repeat these ideas):\n");
      for (String headline : request.recentHeadlines()) {
        sb.append("- ").append(headline).append('\n');
      }
    }
  }

  /** The per-template "key (\"name\"): fields ...; palettes ..." catalogue lines, shared by the
   *  single-post AVAILABLE TEMPLATES listing and the carousel SLIDE TEMPLATES listing — only
   *  which {@code templates} list differs. */
  private static void appendTemplateCatalog(StringBuilder sb, List<InstagramTemplate> templates) {
    for (InstagramTemplate template : templates) {
      sb.append("- ").append(template.key()).append(" (\"").append(template.displayName())
          .append("\"): fields ");
      List<String> fieldDescriptions = new ArrayList<>();
      for (TemplateField field : template.fields()) {
        fieldDescriptions.add(field.name() + " (max " + field.maxChars() + " chars"
            + (field.required() ? ", required" : ", optional") + ")");
      }
      sb.append(String.join(", ", fieldDescriptions));
      sb.append("; palettes ").append(template.palettes()).append('\n');
    }
    // Only when a photo template is actually on offer: with the photo templates out of
    // generation this note pointed at templates absent from the catalogue above, and the model
    // resolved the contradiction by stuffing image_brief into slides whose template does not
    // declare it — failing the whole brief in the validator.
    if (templates.stream().anyMatch(t -> InstagramTemplates.isPhotoTemplate(t.key()))) {
      sb.append("\nTemplates whose name contains \"photo\" carry a picture region. For those, ")
          .append("also fill image_brief: 3-10 mood words describing a decorative background ")
          .append("illustration (textures, patterns, scenery, atmosphere). Never describe text, ")
          .append("people, or the product itself — the picture is ambience, the words on the ")
          .append("card carry the message.\n");
    }
  }

  /** Grounding, shared verbatim by both prompts. This post goes out on a real business's public
   *  feed under the owner's name: an invented price is a commercial claim they never made, and an
   *  invented testimonial is a banned unfair commercial practice under the EU UCPD/Omnibus rules.
   *  Empty beats plausible. */
  private static void appendStayGrounded(StringBuilder sb) {
    sb.append("\nSTAY GROUNDED — this is published on the business's own public Instagram ")
        .append("account, in their name:\n")
        .append("- Never state a price, discount, percentage, time or offer that does not appear ")
        .append("in TODAY or the OWNER NOTE above. If you do not have it, leave the field empty ")
        .append("rather than guessing a plausible one.\n")
        .append("- Never invent a customer quote, a review or an attribution. On quote-card, ")
        .append("write the owner's own words about their own business and attribute them to the ")
        .append("business itself.\n")
        .append("- Write nothing you could not point at in the material above.");
  }

  private static String buildRetryPrompt(List<String> violations) {
    StringBuilder sb = new StringBuilder();
    sb.append("That output broke the template contract. Fix every violation below and return a ")
        .append("new, complete JSON object (not a diff):\n");
    for (String violation : violations) {
      sb.append("- ").append(violation).append('\n');
    }
    return sb.toString();
  }

  // ── Output schema ────────────────────────────────────────────────────────────

  private static Map<String, Object> buildOutputConfig(boolean brandAvailable) {
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("type", "object");

    Map<String, Integer> fieldMaxLengths = unionFieldMaxLengths();
    Map<String, Object> properties = new LinkedHashMap<>();
    // generationSingles(), not keys()/ALL: photo templates no longer offered to a fresh
    // generation — see InstagramTemplates#generationSingles.
    properties.put("template_key", Map.of("type", "string", "enum",
        InstagramTemplates.generationSingles().stream().map(InstagramTemplate::key).toList()));
    // Presets always; "brand" only when this bot actually has colours configured — offering it
    // to an unconfigured bot would let the model pick a palette the renderer must refuse.
    List<String> paletteEnum = new ArrayList<>(InstagramTemplates.PRESET_PALETTES);
    if (brandAvailable) {
      paletteEnum.add(InstagramTemplates.PALETTE_BRAND);
    }
    properties.put("palette", Map.of("type", "string", "enum", List.copyOf(paletteEnum)));
    properties.put("headline", Map.of(
        "type", "string", "maxLength", fieldMaxLengths.getOrDefault("headline", 0)));
    properties.put("body", Map.of(
        "type", "string", "maxLength", fieldMaxLengths.getOrDefault("body", 0)));
    properties.put("price", Map.of(
        "type", "string", "maxLength", fieldMaxLengths.getOrDefault("price", 0)));
    // image_brief only while a template that declares it is on offer (none is, since the photo
    // templates left generation): additionalProperties=false then makes the field impossible to
    // emit, instead of a schema-legal field CreativeBriefValidator must reject.
    if (declaresField(InstagramTemplates.generationSingles(), "image_brief")) {
      properties.put("image_brief", Map.of(
          "type", "string", "maxLength", fieldMaxLengths.getOrDefault("image_brief", 0)));
    }
    properties.put("caption", Map.of(
        "type", "string", "maxLength", CreativeBriefValidator.CAPTION_LIMIT));
    // No maxItems here, deliberately: Anthropic's structured-output validator rejects it on
    // arrays ("For 'array' type, property 'maxItems' is not supported" — a prod 400). The cap is
    // CreativeBriefValidator.MAX_HASHTAGS's job, enforced after parsing with the one retry, and
    // the prompt already tells the model the limit in prose.
    properties.put("hashtags", Map.of(
        "type", "array",
        "items", Map.of("type", "string")));
    schema.put("properties", properties);
    schema.put("required", List.of(
        "template_key", "palette", "headline", "body", "price", "caption", "hashtags"));
    schema.put("additionalProperties", false);

    Map<String, Object> format = new LinkedHashMap<>();
    format.put("type", "json_schema");
    format.put("schema", schema);

    Map<String, Object> outputConfig = new LinkedHashMap<>();
    outputConfig.put("effort", "medium");
    outputConfig.put("format", format);
    return outputConfig;
  }

  /** For each field name declared by any template, the largest {@code maxChars} any template
   *  gives it. The per-template (tighter) ceiling is enforced afterwards by {@link
   *  CreativeBriefValidator}, not by this schema. */
  private static Map<String, Integer> unionFieldMaxLengths() {
    Map<String, Integer> max = new LinkedHashMap<>();
    for (InstagramTemplate template : InstagramTemplates.ALL) {
      for (TemplateField field : template.fields()) {
        max.merge(field.name(), field.maxChars(), Math::max);
      }
    }
    return max;
  }

  /** Same envelope as {@link #buildOutputConfig}, but the inner schema is a deck: one palette,
   *  an array of slides (each a {@code template_key}/{@code headline}/{@code body}/{@code price}
   *  object), a caption, and hashtags. Per-slide {@code maxLength} is deliberately absent on the
   *  copy fields — their ceiling depends on which of the carousel templates the slide uses, a
   *  cross-field constraint the schema cannot express, so {@link
   *  CreativeBriefValidator#carouselViolations} owns it after parsing, same as the single-post
   *  path owns per-template ceilings. {@code image_brief} would be the exception (it reads the
   *  same on every photo artboard, so its ceiling is expressible here), but it is only included
   *  while an offered template actually declares it — see {@link #declaresField}.
   *
   *  <p>{@code minItems}/{@code maxItems} are deliberately absent from both the {@code slides}
   *  and {@code hashtags} arrays too, for the same reason {@link #buildOutputConfig} omits
   *  {@code maxItems} on {@code hashtags}: Anthropic's structured-output validator rejects it on
   *  arrays (a prod 400). The 3–10 slide count and the hashtag cap are stated in prose in {@link
   *  #buildCarouselPrompt} and enforced after parsing, on the one retry, by {@link
   *  CreativeBriefValidator#carouselViolations}. */
  private static Map<String, Object> buildCarouselOutputConfig(boolean brandAvailable) {
    List<String> palettes = new ArrayList<>(InstagramTemplates.PRESET_PALETTES);
    if (brandAvailable) {
      palettes.add(InstagramTemplates.PALETTE_BRAND);
    }
    // generationCarousel(), not carouselKeys()/CAROUSEL: carousel-photo-item no longer offered
    // to a fresh generation — see InstagramTemplates#generationCarousel.
    List<InstagramTemplate> offered = InstagramTemplates.generationCarousel();
    List<String> carouselTemplateKeys = offered.stream().map(InstagramTemplate::key).toList();
    Map<String, Object> slideProperties = new LinkedHashMap<>();
    slideProperties.put("template_key", Map.of("type", "string", "enum", carouselTemplateKeys));
    slideProperties.put("headline", Map.of("type", "string"));
    slideProperties.put("body", Map.of("type", "string"));
    slideProperties.put("price", Map.of("type", "string"));
    // image_brief only while a template that declares it is on offer (none is, since
    // carousel-photo-item left generation — same reasoning as buildOutputConfig). When offered,
    // it is the one per-slide field whose ceiling does NOT depend on which carousel template the
    // slide picked — every photo artboard declares the same 200 — so unlike its siblings here it
    // can carry a maxLength. A property-level string maxLength, not an array-level
    // minItems/maxItems: those stay absent, see this method's doc comment.
    if (declaresField(offered, "image_brief")) {
      slideProperties.put("image_brief", Map.of(
          "type", "string", "maxLength", unionFieldMaxLengths().getOrDefault("image_brief", 0)));
    }
    Map<String, Object> slideSchema = Map.of(
        "type", "object",
        "properties", slideProperties,
        // body too, not just template_key/headline: every offered carousel template declares
        // body and carousel-item requires it — leaving it schema-optional produced item slides
        // with body empty, failing the deck contract after parsing.
        "required", List.of("template_key", "headline", "body"),
        "additionalProperties", false);
    Map<String, Object> schema = Map.of(
        "type", "object",
        "properties", Map.of(
            "palette", Map.of("type", "string", "enum", palettes),
            "slides", Map.of("type", "array", "items", slideSchema),
            "caption", Map.of("type", "string"),
            "hashtags", Map.of("type", "array", "items", Map.of("type", "string"))),
        "required", List.of("palette", "slides", "caption", "hashtags"),
        "additionalProperties", false);
    return Map.of("effort", "medium",
        "format", Map.of("type", "json_schema", "schema", schema));
  }

  /** Same envelope again, but the slide object carries no {@code template_key} at all — every
   *  slide is {@link InstagramTemplates#AI_DESIGN}, the only choice, set directly when mapping
   *  the wire (see {@link #callAiDesign}) rather than offered as an enum. Unlike {@link
   *  #buildCarouselOutputConfig}, each copy field DOES carry its {@code maxLength}: there is only
   *  one template in play here, so — unlike the carousel case, where the ceiling depends on
   *  which of several carousel templates the slide picked — the ceiling is no longer a
   *  cross-field constraint the schema cannot express. {@code minItems}/{@code maxItems} are
   *  still absent from {@code slides} and {@code hashtags}, for the same prod-400 reason
   *  documented on {@link #buildCarouselOutputConfig}. */
  private static Map<String, Object> buildAiDesignOutputConfig(boolean brandAvailable) {
    List<String> palettes = new ArrayList<>(InstagramTemplates.PRESET_PALETTES);
    if (brandAvailable) {
      palettes.add(InstagramTemplates.PALETTE_BRAND);
    }
    InstagramTemplate aiDesign = InstagramTemplates.AI_DESIGN;
    Map<String, Object> slideSchema = Map.of(
        "type", "object",
        "properties", Map.of(
            "headline", Map.of("type", "string", "maxLength", maxCharsOf(aiDesign, "headline")),
            "body", Map.of("type", "string", "maxLength", maxCharsOf(aiDesign, "body")),
            "price", Map.of("type", "string", "maxLength", maxCharsOf(aiDesign, "price")),
            "design_brief", Map.of(
                "type", "string", "maxLength", maxCharsOf(aiDesign, "design_brief")),
            // Micro-copy lines for the poster's vignettes. Item maxLength is fine (it is a
            // string schema); the LINE COUNT cap stays out of the schema — minItems/maxItems on
            // arrays is the documented prod-400 — and is stated in prose + enforced by the
            // registry's 300-char ceiling on the joined field.
            "scene_text", Map.of(
                "type", "array",
                "items", Map.of("type", "string", "maxLength", 40))),
        "required", List.of("headline", "design_brief"),
        "additionalProperties", false);
    Map<String, Object> schema = Map.of(
        "type", "object",
        "properties", Map.of(
            "palette", Map.of("type", "string", "enum", palettes),
            "slides", Map.of("type", "array", "items", slideSchema),
            "caption", Map.of("type", "string", "maxLength", CreativeBriefValidator.CAPTION_LIMIT),
            "hashtags", Map.of("type", "array", "items", Map.of("type", "string"))),
        "required", List.of("palette", "slides", "caption", "hashtags"),
        "additionalProperties", false);
    return Map.of("effort", "medium",
        "format", Map.of("type", "json_schema", "schema", schema));
  }

  private static int maxCharsOf(InstagramTemplate template, String fieldName) {
    return template.field(fieldName).map(TemplateField::maxChars).orElse(0);
  }

  /** Whether any of the offered templates declares {@code fieldName} — a field no offered
   *  template declares must not appear in the schema (or the prompt), or the model fills it and
   *  {@link CreativeBriefValidator} has to fail the brief for it. */
  private static boolean declaresField(List<InstagramTemplate> templates, String fieldName) {
    return templates.stream().anyMatch(t -> t.field(fieldName).isPresent());
  }

  // ── Wire-format records ─────────────────────────────────────────────────────

  private record Parsed(CreativeBrief brief, String rawJson) {}

  private record ParsedCarousel(CarouselBrief brief, String rawJson) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record AnthropicResponse(List<Block> content,
                            @JsonProperty("stop_reason") String stopReason,
                            Map<String, Object> usage) {}

  record Block(String type, String text) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record CarouselWire(String palette, String caption, List<String> hashtags,
                       List<SlideWire> slides) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record SlideWire(@JsonProperty("template_key") String templateKey,
                    String headline, String body, String price,
                    @JsonProperty("image_brief") String imageBrief) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record AiDesignWire(String palette, String caption, List<String> hashtags,
                       List<AiDesignSlideWire> slides) {}

  /** No {@code template_key} — every slide is {@link InstagramTemplates#AI_DESIGN}, see {@link
   *  #callAiDesign}. {@code scene_text} arrives as an array of short lines and is stored
   *  newline-joined in the slide's fields. */
  @JsonIgnoreProperties(ignoreUnknown = true)
  record AiDesignSlideWire(String headline, String body, String price,
                            @JsonProperty("design_brief") String designBrief,
                            @JsonProperty("scene_text") List<String> sceneText) {}

  /** The model's flat JSON response — {@code template_key}/{@code palette} plus whichever of
   *  {@code headline}/{@code body}/{@code price}/{@code image_brief} the chosen template uses
   *  (the rest come back null and are dropped, see {@link #fieldsOf}), plus {@code caption}/
   *  {@code hashtags}. */
  record CreativeBriefWire(
      @JsonProperty("template_key") String templateKey,
      String palette,
      String headline,
      String body,
      String price,
      @JsonProperty("image_brief") String imageBrief,
      String caption,
      List<String> hashtags) {}
}
