package com.expressai.external.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.InstagramCreativeGateway;
import com.expressai.application.port.out.InstagramCreativeGateway.BriefRequest;
import com.expressai.domain.instagram.CreativeBrief;
import com.expressai.domain.instagram.InstagramTemplate;
import com.expressai.domain.instagram.InstagramTemplates;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class AnthropicInstagramCreativeGatewayTest {

  private static final String URI = "https://api.anthropic.test/v1/messages";

  private static final BriefRequest REQUEST = new BriefRequest(
      "Casa Ejemplo",
      "Cocina casera, directa, sin florituras.",
      "es",
      "hoy empujamos el postre nuevo",
      "Hoy: lentejas caseras, 8,50 EUR. Corte de pedidos 11:30.",
      List.of("Dos platos, un Bizum"));

  private static BriefRequest request() {
    return REQUEST;
  }

  private RestTemplate restTemplate;
  private MockRestServiceServer server;
  private InstagramCreativeGateway gateway;

  @BeforeEach
  void setUp() {
    restTemplate = new RestTemplate();
    server = MockRestServiceServer.bindTo(restTemplate).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://api.anthropic.test")
        .requestFactory(restTemplate.getRequestFactory())
        .build();
    gateway = new AnthropicInstagramCreativeGateway(client, "claude-opus-5", new ObjectMapper());
  }

  private static String validPayload() {
    return """
        {"content":[{"type":"text","text":"{\\"template_key\\":\\"offer-card\\",\
        \\"palette\\":\\"signal-green\\",\\"headline\\":\\"Postre nuevo\\",\
        \\"body\\":\\"Pide antes de las 11:30\\",\\"caption\\":\\"Hoy toca postre.\\",\
        \\"hashtags\\":[\\"#benicassim\\"]}"}]}
        """;
  }

  /** Same shape as {@link #validPayload()} but with a 60-character headline — offer-card's
   *  headline field caps at 42, so {@code CreativeBriefValidator} rejects it and the gateway
   *  must retry once. */
  private static String overLongHeadlinePayload() {
    String headline = "A".repeat(60);
    return """
        {"content":[{"type":"text","text":"{\\"template_key\\":\\"offer-card\\",\
        \\"palette\\":\\"signal-green\\",\\"headline\\":\\"%s\\",\
        \\"body\\":\\"Pide antes de las 11:30\\",\\"caption\\":\\"Hoy toca postre.\\",\
        \\"hashtags\\":[\\"#benicassim\\"]}"}]}
        """.formatted(headline);
  }

  /** A carousel deck: cover, one item, a closing CTA — matching {@link CarouselWire}. Built by
   *  escaping a plain JSON string rather than hand-counting backslashes like {@link
   *  #validPayload()} does, since the carousel wire nests one array level deeper. */
  private static String validCarouselPayload() {
    String text = "{\"palette\":\"signal-green\",\"caption\":\"Menu semanal\","
        + "\"hashtags\":[\"#ana\"],\"slides\":["
        + "{\"template_key\":\"carousel-cover\",\"headline\":\"Bienvenido\","
        + "\"body\":\"Prueba de menu\"},"
        + "{\"template_key\":\"carousel-item\",\"headline\":\"Paella\","
        + "\"body\":\"Rica y calentita\",\"price\":\"12 EUR\"},"
        + "{\"template_key\":\"carousel-cta\",\"headline\":\"Pide ya\","
        + "\"body\":\"Escribenos\"}"
        + "]}";
    String escaped = text.replace("\"", "\\\"");
    return "{\"content\":[{\"type\":\"text\",\"text\":\"" + escaped + "\"}]}";
  }

  /** An {@code ai-design} deck with 2 slides — used to prove a single-post request (minSlides=1,
   *  maxSlides=1) rejects it rather than accepting it as a carousel. */
  private static String twoSlideAiDesignPayload() {
    String text = "{\"palette\":\"signal-green\",\"caption\":\"Menu semanal\","
        + "\"hashtags\":[\"#ana\"],\"slides\":["
        + "{\"headline\":\"Bienvenido\",\"design_brief\":\"bold typographic poster\"},"
        + "{\"headline\":\"Paella\",\"design_brief\":\"duotone gradient poster\"}"
        + "]}";
    String escaped = text.replace("\"", "\\\"");
    return "{\"content\":[{\"type\":\"text\",\"text\":\"" + escaped + "\"}]}";
  }

  @Test
  void the_request_names_the_model_and_constrains_the_output_format() {
    server.expect(requestTo(URI))
        .andExpect(method(HttpMethod.POST))
        .andExpect(jsonPath("$.model").value("claude-opus-5"))
        // Adaptive thinking is the default on claude-opus-5; sending "thinking" at all (even
        // {"type":"adaptive"}, let alone the deprecated budget_tokens form) is unnecessary and
        // budget_tokens specifically is rejected with a 400 on this model.
        .andExpect(jsonPath("$.thinking").doesNotExist())
        // Anthropic's structured-output validator rejects `maxItems` on arrays (prod 400,
        // req_011CeQVKnzDYTwTW9PsM8Evt): the hashtag cap is CreativeBriefValidator's job, so the
        // schema must not carry it. Asserted on the raw body so no jsonPath quirk can hide it.
        .andExpect(content().string(org.hamcrest.Matchers.not(
            org.hamcrest.Matchers.containsString("maxItems"))))
        .andExpect(jsonPath("$.output_config.format.type").value("json_schema"))
        // Spring's jsonPath(...).value(Object) converts the parsed value to the expected
        // object's exact runtime class when they differ; List.of(...)'s package-private
        // ImmutableCollections type can't be reconstructed that way (it silently comes back
        // null), so every expected list below is a plain, mutable ArrayList.
        // generationSingles(), not keys()/ALL: photo templates left generation — see
        // InstagramTemplates#generationSingles.
        .andExpect(jsonPath("$.output_config.format.schema.properties.template_key.enum")
            .value(new ArrayList<>(InstagramTemplates.generationSingles().stream()
                .map(InstagramTemplate::key).toList())))
        // Presets only: this request carries no brand palette, so offering "brand" in the enum
        // would let the model pick a palette the renderer must refuse.
        .andExpect(jsonPath("$.output_config.format.schema.properties.palette.enum")
            .value(new ArrayList<>(InstagramTemplates.PRESET_PALETTES)))
        .andExpect(jsonPath("$.output_config.format.schema.required").value(new ArrayList<>(
            List.of("template_key", "palette", "headline", "body", "price", "caption",
                "hashtags"))))
        .andExpect(jsonPath("$.output_config.format.schema.additionalProperties").value(false))
        .andRespond(withSuccess(validPayload(), MediaType.APPLICATION_JSON));

    gateway.generate(REQUEST);

    server.verify();
  }

  @Test
  void a_brand_configured_bot_gets_brand_in_the_palette_enum() {
    server.expect(requestTo(URI))
        .andExpect(jsonPath("$.output_config.format.schema.properties.palette.enum[6]")
            .value(InstagramTemplates.PALETTE_BRAND))
        .andRespond(withSuccess(validPayload(), MediaType.APPLICATION_JSON));

    gateway.generate(new BriefRequest(
        REQUEST.botName(), REQUEST.personality(), REQUEST.language(), REQUEST.ownerNote(),
        REQUEST.todayContext(), REQUEST.recentHeadlines(), List.of("offer-card/signal-green"),
        true));

    server.verify();
  }

  @Test
  void a_valid_response_is_parsed_into_a_brief() {
    server.expect(requestTo(URI))
        .andRespond(withSuccess(validPayload(), MediaType.APPLICATION_JSON));

    CreativeBrief brief = gateway.generate(REQUEST);

    assertThat(brief.templateKey()).isEqualTo("offer-card");
    assertThat(brief.fields()).containsEntry("headline", "Postre nuevo");
    assertThat(brief.hashtags()).containsExactly("#benicassim");
  }

  @Test
  void whitespacePaddedFieldsAreTrimmedBeforeBeingStored() {
    String text = "{\"template_key\":\"offer-card\",\"palette\":\"signal-green\","
        + "\"headline\":\"  Postre nuevo  \",\"body\":\" Pide antes de las 11:30 \","
        + "\"caption\":\"Hoy toca postre.\",\"hashtags\":[\"#benicassim\"]}";
    String payload = "{\"content\":[{\"type\":\"text\",\"text\":\""
        + text.replace("\"", "\\\"") + "\"}]}";
    server.expect(requestTo(URI))
        .andRespond(withSuccess(payload, MediaType.APPLICATION_JSON));

    CreativeBrief brief = gateway.generate(REQUEST);

    assertThat(brief.fields()).containsEntry("headline", "Postre nuevo");
    assertThat(brief.fields()).containsEntry("body", "Pide antes de las 11:30");
    server.verify();
  }

  @Test
  void an_over_long_headline_is_retried_once_with_the_violation_named() {
    server.expect(requestTo(URI))
        .andRespond(withSuccess(overLongHeadlinePayload(), MediaType.APPLICATION_JSON));
    server.expect(requestTo(URI))
        // Scoped to messages[2] (the new retry turn) specifically, not the whole body: the
        // first user turn (messages[0], replayed unchanged) already lists "headline (max 42
        // chars...)" for every template in its catalogue, and the schema itself always has a
        // literal "headline" key — so an unscoped substring match on the full body would pass
        // even if the retry turn carrying the violation were never appended.
        .andExpect(jsonPath("$.messages.length()").value(3))
        .andExpect(jsonPath("$.messages[2].role").value("user"))
        .andExpect(jsonPath("$.messages[2].content", Matchers.containsString("headline")))
        .andExpect(jsonPath("$.messages[2].content", Matchers.containsString("42")))
        .andRespond(withSuccess(validPayload(), MediaType.APPLICATION_JSON));

    CreativeBrief brief = gateway.generate(REQUEST);

    assertThat(brief.templateKey()).isEqualTo("offer-card");
    assertThat(brief.fields()).containsEntry("headline", "Postre nuevo");
    server.verify();
  }

  @Test
  void two_bad_responses_fail_rather_than_returning_a_brief_that_will_clip() {
    server.expect(requestTo(URI))
        .andRespond(withSuccess(overLongHeadlinePayload(), MediaType.APPLICATION_JSON));
    server.expect(requestTo(URI))
        .andRespond(withSuccess(overLongHeadlinePayload(), MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> gateway.generate(REQUEST))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("headline");

    server.verify();
  }

  @Test
  void the_prompt_carries_the_owner_note_and_the_recent_headlines() {
    server.expect(requestTo(URI))
        .andExpect(content().string(Matchers.containsString("hoy empujamos el postre nuevo")))
        .andExpect(content().string(Matchers.containsString("Dos platos, un Bizum")))
        .andRespond(withSuccess(validPayload(), MediaType.APPLICATION_JSON));

    gateway.generate(REQUEST);

    server.verify();
  }

  @Test
  void carouselPromptNamesTheDeckContractAndOnlyCarouselTemplates() {
    String prompt = AnthropicInstagramCreativeGateway.buildCarouselPrompt(new BriefRequest(
        "Ana", "cocina casera", "es", "guía de 5 platos", "TODAY: paella 12€",
        List.of("Ayer paella"), List.of("offer-card/zinc-dark"), false, null));
    assertThat(prompt).contains("carousel-cover");
    assertThat(prompt).contains("carousel-item");
    assertThat(prompt).contains("carousel-cta");
    assertThat(prompt).doesNotContain("offer-card (\"Offer\")"); // single templates not offered
    assertThat(prompt).contains("3"); // the minimum deck size is stated
    assertThat(prompt).doesNotContain("CONTACT:"); // no contact channel configured
  }

  @Test
  void carouselPromptNamesTheBotsContactChannelWhenConfigured() {
    String prompt = AnthropicInstagramCreativeGateway.buildCarouselPrompt(new BriefRequest(
        "Ana", "cocina casera", "es", "guía de 5 platos", "TODAY: paella 12€",
        List.of("Ayer paella"), List.of("offer-card/zinc-dark"), false,
        "WhatsApp +34 600 000 000"));
    assertThat(prompt).contains("CONTACT: WhatsApp +34 600 000 000");
  }

  @Test
  void the_carousel_request_constrains_the_output_format_without_array_size_keywords() {
    server.expect(requestTo(URI))
        .andExpect(method(HttpMethod.POST))
        // Same reason buildOutputConfig omits maxItems on hashtags (see that test above):
        // Anthropic's structured-output validator rejects minItems/maxItems on arrays (prod
        // 400). Neither the slides array nor the hashtags array may carry either keyword — the
        // 3-10 slide count and the hashtag cap are stated in prose in the prompt instead and
        // enforced after parsing by CreativeBriefValidator.carouselViolations. Asserted on the
        // raw body so no jsonPath quirk can hide it.
        .andExpect(content().string(Matchers.not(Matchers.containsString("maxItems"))))
        .andExpect(content().string(Matchers.not(Matchers.containsString("minItems"))))
        // generationCarousel(), not carouselKeys()/CAROUSEL: carousel-photo-item left
        // generation — see InstagramTemplates#generationCarousel.
        .andExpect(jsonPath("$.output_config.format.schema.properties.slides.items.properties"
            + ".template_key.enum").value(new ArrayList<>(InstagramTemplates.generationCarousel()
                .stream().map(InstagramTemplate::key).toList())))
        .andRespond(withSuccess(validCarouselPayload(), MediaType.APPLICATION_JSON));

    gateway.generateCarousel(REQUEST);

    server.verify();
  }

  @Test
  void the_prompt_forbids_inventing_a_price_or_a_customer_quote() {
    // The post lands on a real business's public feed under their name. A made-up price is a
    // commercial claim they never made; a made-up testimonial is a banned unfair commercial
    // practice under the EU UCPD/Omnibus rules. Neither is something the JSON schema can express,
    // so the prompt has to carry it.
    server.expect(requestTo(URI))
        .andExpect(content().string(Matchers.containsString("STAY GROUNDED")))
        .andExpect(content().string(Matchers.containsString(
            "Never state a price, discount, percentage, time or offer that does not appear")))
        .andExpect(content().string(Matchers.containsString(
            "Never invent a customer quote, a review or an attribution")))
        .andRespond(withSuccess(validPayload(), MediaType.APPLICATION_JSON));

    gateway.generate(REQUEST);

    server.verify();
  }

  @Test
  void promptsCarryNoImageBriefNoteWhileNoPhotoTemplateIsOffered() {
    // Photo templates left generation (InstagramTemplates#generationSingles/generationCarousel),
    // so a note telling the model to fill image_brief "for templates whose name contains photo"
    // points at templates that are not in the catalogue — the model resolves the contradiction
    // by stuffing image_brief into carousel-cover/carousel-item slides, and the validator then
    // fails the whole deck ("field 'image_brief' is not part of template ...", prod 2026-08-28).
    String single = AnthropicInstagramCreativeGateway.buildPrompt(REQUEST);
    String carousel = AnthropicInstagramCreativeGateway.buildCarouselPrompt(REQUEST);
    for (String prompt : List.of(single, carousel)) {
      assertThat(prompt).doesNotContain("image_brief");
      assertThat(prompt).doesNotContain("picture region");
    }
  }

  @Test
  void schemasOfferNoImageBriefWhileNoPhotoTemplateIsOffered() {
    // Same contradiction as the prompt note, enforced at the schema layer: with
    // additionalProperties=false and no image_brief property, the model cannot emit the field
    // the validator would have to reject.
    server.expect(requestTo(URI))
        .andExpect(jsonPath("$.output_config.format.schema.properties.image_brief")
            .doesNotExist())
        .andRespond(withSuccess(validPayload(), MediaType.APPLICATION_JSON));
    gateway.generate(REQUEST);
    server.verify();

    server.reset();
    server.expect(requestTo(URI))
        .andExpect(jsonPath("$.output_config.format.schema.properties.slides.items.properties"
            + ".image_brief").doesNotExist())
        .andRespond(withSuccess(validCarouselPayload(), MediaType.APPLICATION_JSON));
    gateway.generateCarousel(REQUEST);
    server.verify();
  }

  @Test
  void carouselSlideSchemaRequiresBody() {
    // Every offered carousel template declares body and carousel-item requires it; leaving it
    // optional in the schema produced decks whose item slides arrived with body empty and
    // failed the deck contract ("field 'body' is required and was empty", prod 2026-08-28).
    server.expect(requestTo(URI))
        .andExpect(jsonPath("$.output_config.format.schema.properties.slides.items.required")
            .value(new ArrayList<>(List.of("template_key", "headline", "body"))))
        .andRespond(withSuccess(validCarouselPayload(), MediaType.APPLICATION_JSON));

    gateway.generateCarousel(REQUEST);

    server.verify();
  }

  @Test
  void aiDesignPromptDemandsDirectionsAndNamesNoTemplates() {
    String prompt = AnthropicInstagramCreativeGateway.buildAiDesignPrompt(request(), true);
    assertTrue(prompt.contains("design_brief"));
    assertTrue(prompt.contains("ART DIRECTION"));
    assertFalse(prompt.contains("offer-card"));
    assertFalse(prompt.contains("photo-card"));
  }

  @Test
  void aiDesignPromptCarriesTheOwnersDesignDirectionWhenGiven() {
    BriefRequest with = new BriefRequest(
        "Ana", "cocina casera", "es", "hoy postre", "TODAY: paella 12€",
        List.of(), List.of(), false, null, "minimalista, fondo negro, tipografía enorme", null);
    String prompt = AnthropicInstagramCreativeGateway.buildAiDesignPrompt(with, false);
    assertThat(prompt).contains("OWNER DESIGN DIRECTION");
    assertThat(prompt).contains("minimalista, fondo negro, tipografía enorme");
    // Absent when not given — an empty labelled block would read as an instruction to obey
    // nothing.
    assertThat(AnthropicInstagramCreativeGateway.buildAiDesignPrompt(request(), false))
        .doesNotContain("OWNER DESIGN DIRECTION");
  }

  @Test
  void aNotelessPromptCarriesTheBusinessMaterialAndTheFindYourOwnAngleInstruction() {
    BriefRequest noteless = new BriefRequest(
        "Ana", "cocina casera", "es", null, "TODAY: paella 12€",
        List.of(), List.of(), false, null, null,
        "— menu.txt:\nPaella de marisco los jueves.\nEnabled services on this bot: SURVEYS");
    for (String prompt : List.of(
        AnthropicInstagramCreativeGateway.buildPrompt(noteless),
        AnthropicInstagramCreativeGateway.buildCarouselPrompt(noteless),
        AnthropicInstagramCreativeGateway.buildAiDesignPrompt(noteless, false))) {
      assertThat(prompt).contains("BUSINESS MATERIAL");
      assertThat(prompt).contains("Paella de marisco los jueves");
      assertThat(prompt).contains("Pick ONE concrete, specific angle");
    }
    // A generation with a note never carries the block — the note is the angle.
    assertThat(AnthropicInstagramCreativeGateway.buildPrompt(request()))
        .doesNotContain("BUSINESS MATERIAL");
  }

  @Test
  void aiDesignCarouselPromptQuotesTheEnforcedMinimumOfTwo() {
    // The gateway enforces minSlides=2 for an AI carousel (generateAiDesign), not
    // MIN_GENERATED_SLIDES (3) — the template-carousel path's floor. The quoted minimum must
    // match what CreativeBriefValidator.aiViolations actually enforces, or a compliant 2-slide
    // AI carousel gets told by the prompt that it needed 3.
    String prompt = AnthropicInstagramCreativeGateway.buildAiDesignPrompt(request(), true);
    assertThat(prompt).contains("deck of 2 to");
  }

  @Test
  void aiDesignSinglePromptDemandsExactlyOneSlide() {
    String prompt = AnthropicInstagramCreativeGateway.buildAiDesignPrompt(request(), false);
    assertThat(prompt).contains("EXACTLY ONE slide");
  }

  @Test
  void aiDesignPromptAsksForArtDirectionAndGroundedSceneText() {
    String prompt = AnthropicInstagramCreativeGateway.buildAiDesignPrompt(request(), false);
    // The brief must be real art direction — a layout archetype, not "nice poster" — and the
    // vignette micro-copy is opt-in, short, and under the same grounding rules as everything
    // else. Both halves close the "very basic designs" gap without letting the image model
    // invent a single word.
    assertThat(prompt).contains("ART DIRECTION");
    assertThat(prompt).contains("layout archetype");
    assertThat(prompt).contains("scene_text");
    assertThat(prompt).contains("The copy fields plus scene_text are the ONLY text");
  }

  @Test
  void aTruncatedResponseIsNamedAsTheBudgetProblemItIs() {
    // Adaptive thinking spends from max_tokens on claude-opus-5, and a long AI-design deck can
    // exhaust the budget mid-JSON. The raw symptom is a Jackson "expecting closing quote" at
    // some column — useless to an operator. stop_reason tells the truth, so it must win.
    String truncated = "{\"stop_reason\":\"max_tokens\",\"content\":[{\"type\":\"text\","
        + "\"text\":\"{\\\"palette\\\":\\\"signal-green\\\",\\\"caption\\\":\\\"cut off mid\"}]}";
    server.expect(requestTo(URI))
        .andExpect(jsonPath("$.max_tokens").value(16384))
        .andRespond(withSuccess(truncated, MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> gateway.generateAiDesign(REQUEST, false))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("max_tokens");
    server.verify();
  }

  @Test
  void aiDesignSceneTextArrivesAsLinesAndIsStoredNewlineJoined() {
    String text = "{\"palette\":\"signal-green\",\"caption\":\"Reservas\","
        + "\"hashtags\":[\"#ana\"],\"slides\":["
        + "{\"headline\":\"Reserva desde el chat\",\"design_brief\":\"split hero, chat vignette "
        + "right, headline left\",\"scene_text\":[\"¿Qué te gustaría hacer?\","
        + "\"Quiero cambiar mi cita.\",\"  \",\"¡Listo!\"]}]}";
    String payload = "{\"content\":[{\"type\":\"text\",\"text\":\""
        + text.replace("\"", "\\\"") + "\"}]}";
    server.expect(requestTo(URI))
        .andRespond(withSuccess(payload, MediaType.APPLICATION_JSON));

    var brief = gateway.generateAiDesign(REQUEST, false);

    // Blank lines dropped, the rest joined with newlines — the exact shape
    // InstagramSlideRenderSupport.exactTextOf fans back out per line.
    assertThat(brief.slides().get(0).fields())
        .containsEntry("scene_text",
            "¿Qué te gustaría hacer?\nQuiero cambiar mi cita.\n¡Listo!");
    server.verify();
  }

  @Test
  void aSingleAiDesignRequestThatComesBackWithTwoSlidesIsRetriedThenRejected() {
    // Finding 1: a "single" AI post must not be accepted, paid for and published as a carousel
    // just because the JSON schema has no array-size bounds. Two bad responses in a row must
    // fail loudly rather than silently publishing a 2-slide deck as a single post.
    server.expect(requestTo(URI))
        .andRespond(withSuccess(twoSlideAiDesignPayload(), MediaType.APPLICATION_JSON));
    server.expect(requestTo(URI))
        .andExpect(jsonPath("$.messages[2].content",
            Matchers.containsString("exactly 1 slide")))
        .andRespond(withSuccess(twoSlideAiDesignPayload(), MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> gateway.generateAiDesign(REQUEST, false))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("exactly 1 slide");

    server.verify();
  }

  @Test
  void singleAndCarouselPromptsNoLongerOfferPhotoTemplates() {
    assertFalse(AnthropicInstagramCreativeGateway.buildPrompt(request()).contains("photo-card"));
    assertFalse(AnthropicInstagramCreativeGateway.buildCarouselPrompt(request())
        .contains("carousel-photo-item"));
  }
}
