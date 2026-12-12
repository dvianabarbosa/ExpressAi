package com.expressai.domain.instagram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.expressai.domain.instagram.CarouselBrief.SlideCopy;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CreativeBriefValidatorTest {

  private CreativeBrief valid() {
    return new CreativeBrief(
        "offer-card",
        "signal-green",
        Map.of("headline", "Dos platos, un Bizum", "body", "Pide antes de las 11:30"),
        "Hoy toca lentejas caseras.",
        List.of("#benicassim", "#comidacasera"));
  }

  @Test
  void a_well_formed_brief_has_no_violations() {
    assertThat(CreativeBriefValidator.violations(valid())).isEmpty();
  }

  @Test
  void an_unknown_template_is_a_violation() {
    CreativeBrief brief = new CreativeBrief(
        "does-not-exist", "signal-green", Map.of(), "", List.of());

    assertThat(CreativeBriefValidator.violations(brief))
        .anySatisfy(v -> assertThat(v).contains("does-not-exist"));
  }

  @Test
  void a_palette_the_template_does_not_support_is_a_violation() {
    CreativeBrief brief = new CreativeBrief(
        "offer-card",
        "not-a-palette",
        Map.of("headline", "Hola", "body", "Que tal"),
        "",
        List.of());

    assertThat(CreativeBriefValidator.violations(brief))
        .anySatisfy(v -> assertThat(v).contains("palette"));
  }

  @Test
  void an_over_long_field_names_the_field_and_both_numbers() {
    int max = InstagramTemplates.byKey("offer-card").orElseThrow().fields().stream()
        .filter(f -> f.name().equals("headline")).findFirst().orElseThrow().maxChars();
    CreativeBrief brief = new CreativeBrief(
        "offer-card",
        "signal-green",
        Map.of("headline", "x".repeat(max + 5), "body", "ok"),
        "",
        List.of());

    assertThat(CreativeBriefValidator.violations(brief))
        .anySatisfy(v -> assertThat(v).contains("headline").contains(String.valueOf(max)));
  }

  @Test
  void a_missing_required_field_is_a_violation() {
    CreativeBrief brief = new CreativeBrief(
        "offer-card", "signal-green", Map.of("headline", "Solo esto"), "", List.of());

    assertThat(CreativeBriefValidator.violations(brief))
        .anySatisfy(v -> assertThat(v).contains("body"));
  }

  @Test
  void a_field_the_template_does_not_declare_is_a_violation() {
    // Not academic: "price" sits in the model's JSON schema `required` list for all six templates
    // while only menu-of-the-day and new-product declare it, so this fires in production whenever
    // the model returns a non-blank price on one of the other four. It is also the guard that
    // stops a fabricated price being painted on an artboard that has nowhere to put it.
    CreativeBrief brief = new CreativeBrief(
        "offer-card",
        "signal-green",
        Map.of("headline", "Hola", "body", "Que tal", "price", "5,90 €"),
        "",
        List.of());

    assertThat(CreativeBriefValidator.violations(brief))
        .anySatisfy(v -> assertThat(v).contains("price").contains("not part of"));
  }

  @Test
  void a_template_that_does_declare_price_accepts_it() {
    // The other half of the pair: the violation above must be about the template contract, not
    // about the field name.
    CreativeBrief brief = new CreativeBrief(
        "menu-of-the-day",
        "signal-green",
        Map.of("headline", "Menu del dia", "body", "Lentejas y pollo", "price", "9,90 €"),
        "",
        List.of());

    assertThat(CreativeBriefValidator.violations(brief)).isEmpty();
  }

  @Test
  void more_than_eight_hashtags_is_a_violation() {
    CreativeBrief brief = new CreativeBrief(
        "offer-card",
        "signal-green",
        Map.of("headline", "Hola", "body", "Que tal"),
        "",
        List.of("#a", "#b", "#c", "#d", "#e", "#f", "#g", "#h", "#i"));

    assertThat(CreativeBriefValidator.violations(brief))
        .anySatisfy(v -> assertThat(v).contains("hashtag"));
  }

  @Test
  void caption_plus_hashtags_over_2200_is_a_violation_even_when_each_part_fits() {
    // The caption alone is legal; the appended hashtags push the published text over Instagram's
    // ceiling. Per-field maxLength cannot express this, which is exactly why it is checked here.
    CreativeBrief brief = new CreativeBrief(
        "offer-card",
        "signal-green",
        Map.of("headline", "Hola", "body", "Que tal"),
        "x".repeat(CreativeBriefValidator.CAPTION_LIMIT - 10),
        List.of("#unhashtagmuylargodeverdad"));

    assertThat(CreativeBriefValidator.violations(brief))
        .anySatisfy(v -> assertThat(v).contains("2200"));
  }

  private static CarouselBrief.SlideCopy cover() {
    return new CarouselBrief.SlideCopy("carousel-cover", Map.of("headline", "Guía de la casa"));
  }
  private static CarouselBrief.SlideCopy item(String headline) {
    return new CarouselBrief.SlideCopy("carousel-item",
        Map.of("headline", headline, "body", "Con alioli casero y pan de pueblo."));
  }
  private static CarouselBrief.SlideCopy cta() {
    return new CarouselBrief.SlideCopy("carousel-cta", Map.of("headline", "Pide por WhatsApp"));
  }
  private static CarouselBrief deck(CarouselBrief.SlideCopy... slides) {
    return new CarouselBrief("zinc-dark", List.of(slides), "caption", List.of("#tag"));
  }

  @Test
  void aWellFormedDeckPasses() {
    assertEquals(List.of(), CreativeBriefValidator.carouselViolations(
        deck(cover(), item("Patatas bravas"), item("Croquetas"), cta()),
        CreativeBriefValidator.MIN_GENERATED_SLIDES));
  }

  @Test
  void slideCountBoundsAreEnforced() {
    assertFalse(CreativeBriefValidator.carouselViolations(
        deck(cover(), item("solo dos")), CreativeBriefValidator.MIN_GENERATED_SLIDES).isEmpty());
    assertEquals(List.of(), CreativeBriefValidator.carouselViolations(
        deck(cover(), item("dos vale al editar")), CreativeBriefValidator.MIN_EDIT_SLIDES));
    CarouselBrief.SlideCopy[] eleven = new CarouselBrief.SlideCopy[11];
    eleven[0] = cover();
    for (int i = 1; i < 11; i++) eleven[i] = item("plato " + i);
    assertFalse(CreativeBriefValidator.carouselViolations(
        deck(eleven), CreativeBriefValidator.MIN_EDIT_SLIDES).isEmpty());
  }

  @Test
  void coverMustComeFirstAndCtaMustComeLastAtMostOnce() {
    assertFalse(CreativeBriefValidator.carouselViolations(
        deck(item("sin portada"), item("x"), item("y")),
        CreativeBriefValidator.MIN_EDIT_SLIDES).isEmpty());
    assertFalse(CreativeBriefValidator.carouselViolations(
        deck(cover(), cta(), item("cta en medio")),
        CreativeBriefValidator.MIN_EDIT_SLIDES).isEmpty());
    assertFalse(CreativeBriefValidator.carouselViolations(
        deck(cover(), cta(), cta()), CreativeBriefValidator.MIN_EDIT_SLIDES).isEmpty());
  }

  @Test
  void anOwnerEditMayReorderEverySlideIncludingCoverAndCta() {
    // Cover-first and CTA-last are the generation contract — what the model is asked and
    // checked for. The owner reordering their own deck is not the model: every slide is
    // theirs to place, and each artboard renders the same wherever it sits.
    assertEquals(List.of(), CreativeBriefValidator.carouselViolations(
        deck(cover(), cta(), item("cta en medio, editado")),
        CreativeBriefValidator.MIN_EDIT_SLIDES, false));
    assertEquals(List.of(), CreativeBriefValidator.carouselViolations(
        deck(item("portada movida"), cover(), item("x")),
        CreativeBriefValidator.MIN_EDIT_SLIDES, false));
    // Non-positional rules still hold on edit: carousel templates only, field limits.
    assertFalse(CreativeBriefValidator.carouselViolations(
        deck(new CarouselBrief.SlideCopy("offer-card", Map.of("headline", "x")), item("y")),
        CreativeBriefValidator.MIN_EDIT_SLIDES, false).isEmpty());
    // And the two-arg form still enforces the full structure for generation callers.
    assertFalse(CreativeBriefValidator.carouselViolations(
        deck(cover(), cta(), item("cta en medio")),
        CreativeBriefValidator.MIN_GENERATED_SLIDES).isEmpty());
    assertFalse(CreativeBriefValidator.carouselViolations(
        deck(item("sin portada"), item("x"), item("y")),
        CreativeBriefValidator.MIN_GENERATED_SLIDES).isEmpty());
  }

  @Test
  void singlePostTemplatesAreRefusedInsideADeck() {
    CarouselBrief mixed = deck(cover(),
        new CarouselBrief.SlideCopy("offer-card", Map.of("headline", "h", "body", "b")),
        item("x"));
    assertFalse(CreativeBriefValidator.carouselViolations(
        mixed, CreativeBriefValidator.MIN_EDIT_SLIDES).isEmpty());
  }

  @Test
  void perSlideFieldLimitsAreCheckedWithTheSlidePosition() {
    CarouselBrief deck = deck(cover(), item("M".repeat(99)), item("bien"));
    List<String> violations = CreativeBriefValidator.carouselViolations(
        deck, CreativeBriefValidator.MIN_EDIT_SLIDES);
    assertTrue(violations.stream().anyMatch(v -> v.contains("slide 2")), violations.toString());
  }

  @Test
  void carouselTemplatesResolveViaByKeyButStayOutOfSingleMode() {
    assertTrue(InstagramTemplates.byKey("carousel-item").isPresent());
    assertTrue(InstagramTemplates.isCarouselTemplate("carousel-cover"));
    assertFalse(InstagramTemplates.isCarouselTemplate("offer-card"));
    assertFalse(InstagramTemplates.keys().contains("carousel-item"));
  }

  @Test
  void photoTemplatesAcceptAnImageBriefAndRejectAnOverlongOne() {
    CreativeBrief ok = new CreativeBrief("photo-card", "zinc-dark",
        Map.of("headline", "h", "body", "b", "image_brief", "warm textures"), "c", List.of());
    assertEquals(List.of(), CreativeBriefValidator.violations(ok));
    CreativeBrief tooLong = new CreativeBrief("photo-card", "zinc-dark",
        Map.of("headline", "h", "body", "b", "image_brief", "M".repeat(201)), "c", List.of());
    assertFalse(CreativeBriefValidator.violations(tooLong).isEmpty());
  }

  @Test
  void imageBriefIsRejectedOnNonPhotoTemplates() {
    CreativeBrief brief = new CreativeBrief("offer-card", "zinc-dark",
        Map.of("headline", "h", "body", "b", "image_brief", "sneaky"), "c", List.of());
    assertFalse(CreativeBriefValidator.violations(brief).isEmpty()); // unknown field for template
  }

  @Test
  void photoTemplateHelperNamesExactlyTheThree() {
    assertTrue(InstagramTemplates.isPhotoTemplate("photo-card"));
    assertTrue(InstagramTemplates.isPhotoTemplate("photo-menu"));
    assertTrue(InstagramTemplates.isPhotoTemplate("carousel-photo-item"));
    assertFalse(InstagramTemplates.isPhotoTemplate("offer-card"));
    assertFalse(InstagramTemplates.isPhotoTemplate("carousel-item"));
  }

  @Test
  void aiDeckAcceptsFreeStructure() {
    CarouselBrief deck = new CarouselBrief("zinc-dark", List.of(
        new SlideCopy("ai-design", Map.of("headline", "Automatiza tu WhatsApp",
            "design_brief", "bold typographic poster, diagonal composition")),
        new SlideCopy("ai-design", Map.of("headline", "Respuestas 24/7",
            "design_brief", "duotone gradient, large numeral, minimal"))),
        "caption", List.of());
    assertEquals(List.of(), CreativeBriefValidator.aiViolations(deck, 2, CreativeBriefValidator.MAX_SLIDES));
  }

  @Test
  void aiDeckRequiresTheDesignBriefAndOnlyAiSlides() {
    CarouselBrief noBrief = new CarouselBrief("zinc-dark", List.of(
        new SlideCopy("ai-design", Map.of("headline", "h"))), "c", List.of());
    assertFalse(CreativeBriefValidator.aiViolations(noBrief, 1, 1).isEmpty());
    CarouselBrief mixed = new CarouselBrief("zinc-dark", List.of(
        new SlideCopy("offer-card", Map.of("headline", "h", "body", "b"))), "c", List.of());
    assertFalse(CreativeBriefValidator.aiViolations(mixed, 1, 1).isEmpty());
  }

  @Test
  void aSingleAiPostRejectsMoreThanOneSlide() {
    CarouselBrief twoSlides = new CarouselBrief("zinc-dark", List.of(
        new SlideCopy("ai-design", Map.of("headline", "h1", "design_brief", "bold poster")),
        new SlideCopy("ai-design", Map.of("headline", "h2", "design_brief", "duotone poster"))),
        "c", List.of());
    List<String> violations = CreativeBriefValidator.aiViolations(twoSlides, 1, 1);
    assertThat(violations).anySatisfy(
        v -> assertThat(v).isEqualTo("a single AI post needs exactly 1 slide, got 2"));
  }

  @Test
  void aiCarouselCountViolationIsWordedAsARange() {
    CarouselBrief oneSlide = new CarouselBrief("zinc-dark", List.of(
        new SlideCopy("ai-design", Map.of("headline", "h1", "design_brief", "bold poster"))),
        "c", List.of());
    List<String> violations = CreativeBriefValidator.aiViolations(
        oneSlide, 2, CreativeBriefValidator.MAX_SLIDES);
    assertThat(violations).anySatisfy(v -> assertThat(v).isEqualTo(
        "an AI carousel needs between 2 and " + CreativeBriefValidator.MAX_SLIDES
            + " slides, got 1"));
  }

  @Test
  void aiViolationsRejectsMoreThanTheMaxBound() {
    List<SlideCopy> tooMany = java.util.stream.IntStream.range(0, CreativeBriefValidator.MAX_SLIDES + 1)
        .mapToObj(i -> new SlideCopy("ai-design",
            Map.of("headline", "h" + i, "design_brief", "poster " + i)))
        .toList();
    CarouselBrief deck = new CarouselBrief("zinc-dark", tooMany, "c", List.of());
    List<String> violations = CreativeBriefValidator.aiViolations(
        deck, 2, CreativeBriefValidator.MAX_SLIDES);
    assertFalse(violations.isEmpty());
  }

  @Test
  void generationListsExcludePhotoTemplatesButByKeyStillResolvesThem() {
    assertFalse(InstagramTemplates.generationSingles().stream()
        .anyMatch(t -> InstagramTemplates.isPhotoTemplate(t.key())));
    assertFalse(InstagramTemplates.generationCarousel().stream()
        .anyMatch(t -> InstagramTemplates.isPhotoTemplate(t.key())));
    assertTrue(InstagramTemplates.byKey("photo-card").isPresent());
    assertTrue(InstagramTemplates.byKey("ai-design").isPresent());
  }

  // Pin: AI_DESIGN's four limits are mirrored by hand as AI_TEMPLATE in
  // frontend/.../InstagramLabClient.tsx — nothing enforces the two stay in step (the AI template
  // is composer-only, never rendered by the shared web artboard test), so a change here must be
  // deliberate and greppable.
  @Test
  void aiDesignLimitsMatchTheFrontendMirror() {
    assertEquals(
        List.of(
            new TemplateField("headline", 60, true),
            new TemplateField("body", 140, false),
            new TemplateField("price", 12, false),
            new TemplateField("design_brief", 300, true),
            new TemplateField("scene_text", 300, false)),
        InstagramTemplates.AI_DESIGN.fields());
  }
}
