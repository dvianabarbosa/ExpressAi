package com.expressai.domain.instagram;

import java.util.List;
import java.util.Optional;

/** The phase-1 template library. Each entry has a matching {@code {key}.dc.html} artboard in
 *  {@code frontend/lib/ig-templates/}; the two are kept in step by the renderer test, which
 *  fails if an artboard is missing or if a field at its declared maximum overflows its box. */
public final class InstagramTemplates {

  /** Every artboard renders at exactly this size (see {@code frontend/lib/ig-render.mjs}), and
   *  an owner-uploaded replacement must match it exactly so the profile grid framing the
   *  templates were designed for survives the retouch round-trip. */
  public static final int RENDER_WIDTH = 1080;
  public static final int RENDER_HEIGHT = 1350;

  public static final String PALETTE_SIGNAL_GREEN = "signal-green";
  public static final String PALETTE_ZINC_DARK = "zinc-dark";
  public static final String PALETTE_PAPER_LIGHT = "paper-light";
  public static final String PALETTE_TERRACOTTA = "terracotta";
  public static final String PALETTE_CREAM = "cream";
  public static final String PALETTE_DEEP_BLUE = "deep-blue";
  /** The bot's own colours ({@code Bot#brandColors()}). Contract-legal for every template, but
   *  only usable when the bot has colours configured — the generate/edit services guard that,
   *  and the model's schema enum simply omits it for an unconfigured bot. */
  public static final String PALETTE_BRAND = "brand";

  /** The fixed preset palettes — every one has a CSS block baked into each artboard, and every
   *  one is AA-checked (fg/bg and text-on-accent) before it ships. */
  public static final List<String> PRESET_PALETTES = List.of(
      PALETTE_SIGNAL_GREEN, PALETTE_ZINC_DARK, PALETTE_PAPER_LIGHT,
      PALETTE_TERRACOTTA, PALETTE_CREAM, PALETTE_DEEP_BLUE);

  private static final List<String> EVERY_PALETTE = List.of(
      PALETTE_SIGNAL_GREEN, PALETTE_ZINC_DARK, PALETTE_PAPER_LIGHT,
      PALETTE_TERRACOTTA, PALETTE_CREAM, PALETTE_DEEP_BLUE, PALETTE_BRAND);

  public static final List<InstagramTemplate> ALL = List.of(
      new InstagramTemplate("offer-card", "Offer", List.of(
          new TemplateField("headline", 42, true),
          new TemplateField("body", 90, true)), EVERY_PALETTE),
      new InstagramTemplate("menu-of-the-day", "Menu of the day", List.of(
          new TemplateField("headline", 34, true),
          new TemplateField("body", 110, true),
          new TemplateField("price", 12, false)), EVERY_PALETTE),
      new InstagramTemplate("quote-card", "Quote", List.of(
          new TemplateField("headline", 120, true),
          new TemplateField("body", 40, false)), EVERY_PALETTE),
      new InstagramTemplate("announcement", "Announcement", List.of(
          new TemplateField("headline", 48, true),
          new TemplateField("body", 120, true)), EVERY_PALETTE),
      new InstagramTemplate("hours-notice", "Hours or closure", List.of(
          new TemplateField("headline", 36, true),
          new TemplateField("body", 80, true)), EVERY_PALETTE),
      new InstagramTemplate("new-product", "New product", List.of(
          new TemplateField("headline", 40, true),
          new TemplateField("body", 90, true),
          new TemplateField("price", 12, false)), EVERY_PALETTE),
      new InstagramTemplate("photo-card", "Photo card", List.of(
          new TemplateField("headline", 40, true),
          new TemplateField("body", 90, true),
          new TemplateField("image_brief", 200, false)), EVERY_PALETTE),
      new InstagramTemplate("photo-menu", "Photo menu", List.of(
          new TemplateField("headline", 36, true),
          new TemplateField("body", 90, true),
          new TemplateField("price", 12, false),
          new TemplateField("image_brief", 200, false)), EVERY_PALETTE));

  /** Carousel-only artboards, designed for swiping: shared palette, one idea per slide, page
   *  numbers drawn by the renderer. Never offered in single-post mode, and single-post templates
   *  are never valid inside a deck — {@link CreativeBriefValidator} enforces both. */
  public static final List<InstagramTemplate> CAROUSEL = List.of(
      new InstagramTemplate("carousel-cover", "Carousel cover", List.of(
          new TemplateField("headline", 40, true),
          new TemplateField("body", 80, false)), EVERY_PALETTE),
      new InstagramTemplate("carousel-item", "Carousel item", List.of(
          new TemplateField("headline", 36, true),
          new TemplateField("body", 140, true),
          new TemplateField("price", 12, false)), EVERY_PALETTE),
      new InstagramTemplate("carousel-cta", "Carousel closing", List.of(
          new TemplateField("headline", 40, true),
          new TemplateField("body", 90, false)), EVERY_PALETTE),
      new InstagramTemplate("carousel-photo-item", "Carousel photo item", List.of(
          new TemplateField("headline", 36, true),
          new TemplateField("body", 110, true),
          new TemplateField("price", 12, false),
          new TemplateField("image_brief", 200, false)), EVERY_PALETTE));

  /** The free-form AI design brief: instead of filling slots on a fixed artboard, the model
   *  writes {@code design_brief} as a composition instruction handed straight to an image model,
   *  which paints the whole 1080x1350 poster (see {@code InstagramCreativeGateway#
   *  generateAiDesign}). It deliberately joins neither {@link #ALL} nor {@link #CAROUSEL} — no
   *  picker or output-config schema built from those lists offers it — but {@link #byKey} still
   *  resolves it, since a saved AI-designed post must round-trip through the same lookup as
   *  everything else. */
  public static final InstagramTemplate AI_DESIGN = new InstagramTemplate(
      "ai-design", "AI design", List.of(
          new TemplateField("headline", 60, true),
          new TemplateField("body", 140, false),
          new TemplateField("price", 12, false),
          new TemplateField("design_brief", 300, true),
          // Newline-joined micro-copy for the poster's UI vignettes (a chat exchange, a day
          // label, a badge) — written by the creative model under the same grounding rules as
          // every other field, so the image model never invents a word. Rides the slide like
          // design_brief: stored, never rendered as an editable composer field.
          new TemplateField("scene_text", 300, false)), EVERY_PALETTE);

  private static final java.util.Set<String> PHOTO_TEMPLATES =
      java.util.Set.of("photo-card", "photo-menu", "carousel-photo-item");

  public static boolean isPhotoTemplate(String key) {
    return PHOTO_TEMPLATES.contains(key);
  }

  public static boolean isCarouselTemplate(String key) {
    return CAROUSEL.stream().anyMatch(t -> t.key().equals(key));
  }

  public static List<String> carouselKeys() {
    return CAROUSEL.stream().map(InstagramTemplate::key).toList();
  }

  /** {@link #ALL} minus the photo templates: what a fresh single-post generation offers the
   *  model. {@link #ALL} itself is unchanged — a saved photo-template post still resolves via
   *  {@link #byKey} and still renders and edits normally — this list is narrower only for new
   *  generation. */
  public static List<InstagramTemplate> generationSingles() {
    return ALL.stream().filter(t -> !isPhotoTemplate(t.key())).toList();
  }

  /** {@link #CAROUSEL} minus {@code carousel-photo-item}, for the same reason and with the same
   *  caveat as {@link #generationSingles()}. */
  public static List<InstagramTemplate> generationCarousel() {
    return CAROUSEL.stream().filter(t -> !isPhotoTemplate(t.key())).toList();
  }

  private InstagramTemplates() {}

  public static Optional<InstagramTemplate> byKey(String key) {
    return java.util.stream.Stream.concat(
            java.util.stream.Stream.concat(ALL.stream(), CAROUSEL.stream()),
            java.util.stream.Stream.of(AI_DESIGN))
        .filter(t -> t.key().equals(key)).findFirst();
  }

  public static List<String> keys() {
    return ALL.stream().map(InstagramTemplate::key).toList();
  }

  public static List<String> allPalettes() {
    return EVERY_PALETTE;
  }
}
