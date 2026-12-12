package com.expressai.domain.instagram;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Checks a model-produced brief against the template contract.
 *
 *  <p>This exists because the JSON schema sent to the model cannot express everything that
 *  matters: whether the chosen palette is one the chosen template supports (a cross-field
 *  constraint), and whether the caption plus its appended hashtags clear Instagram's ceiling
 *  (a derived length). Violations are phrased for a human and are fed back to the model
 *  verbatim on the single retry. */
public final class CreativeBriefValidator {

  public static final int CAPTION_LIMIT = 2200;
  public static final int MAX_HASHTAGS = 8;

  public static final int MAX_SLIDES = 10;
  public static final int MIN_GENERATED_SLIDES = 3;
  public static final int MIN_EDIT_SLIDES = 2;

  private CreativeBriefValidator() {}

  public static List<String> violations(CreativeBrief brief) {
    List<String> violations = new ArrayList<>();
    Optional<InstagramTemplate> found = InstagramTemplates.byKey(brief.templateKey());
    if (found.isEmpty()) {
      violations.add("template_key '" + brief.templateKey() + "' is not one of "
          + InstagramTemplates.keys());
      return violations; // nothing else can be checked without a template
    }
    InstagramTemplate template = found.get();

    if (!template.palettes().contains(brief.palette())) {
      violations.add("palette '" + brief.palette() + "' is not supported by template '"
          + template.key() + "'; use one of " + template.palettes());
    }

    fieldViolations(template, brief.fields(), "", violations);

    if (brief.hashtags().size() > MAX_HASHTAGS) {
      violations.add("there are " + brief.hashtags().size() + " hashtags; the maximum is "
          + MAX_HASHTAGS);
    }

    int published = brief.publishedCaption().length();
    if (published > CAPTION_LIMIT) {
      violations.add("the caption plus hashtags is " + published
          + " characters; Instagram's limit is " + CAPTION_LIMIT);
    }
    return violations;
  }

  /** Deck-level rules the JSON schema cannot express: count bounds, cover-first, CTA-last-once,
   *  carousel-templates-only, one palette valid for every slide, and the caption ceiling.
   *  {@code minSlides} differs by caller: generation refuses thin decks ({@link
   *  #MIN_GENERATED_SLIDES}); an owner editing may delete down to {@link #MIN_EDIT_SLIDES}.
   *  This two-arg form keeps cover-first and CTA-last — the generation contract. */
  public static List<String> carouselViolations(CarouselBrief brief, int minSlides) {
    return carouselViolations(brief, minSlides, true);
  }

  /** {@code enforceSlotPositions} false relaxes the positional rules — cover-first,
   *  cover-only-first, CTA-last. The model is still asked (and checked) for a
   *  cover-opens/closing-slide-last deck at generation, but an owner reordering their own deck
   *  is not the model: every slide is theirs to place, and each artboard renders the same
   *  wherever it sits. The non-positional rules (carousel templates only, one palette for the
   *  deck, field limits, caption/hashtag ceilings) hold on both paths. */
  public static List<String> carouselViolations(
      CarouselBrief brief, int minSlides, boolean enforceSlotPositions) {
    List<String> violations = new ArrayList<>();
    int count = brief.slides().size();
    if (count < minSlides || count > MAX_SLIDES) {
      violations.add("a carousel needs between " + minSlides + " and " + MAX_SLIDES
          + " slides, got " + count);
      return violations;
    }
    for (int i = 0; i < count; i++) {
      CarouselBrief.SlideCopy slide = brief.slides().get(i);
      String position = "slide " + (i + 1);
      Optional<InstagramTemplate> found = InstagramTemplates.byKey(slide.templateKey());
      if (found.isEmpty() || !InstagramTemplates.isCarouselTemplate(slide.templateKey())) {
        violations.add(position + ": template_key '" + slide.templateKey()
            + "' is not one of " + InstagramTemplates.carouselKeys());
        continue;
      }
      InstagramTemplate template = found.get();
      if (!template.palettes().contains(brief.palette())) {
        violations.add(position + ": palette '" + brief.palette()
            + "' is not supported by template '" + template.key() + "'");
      }
      if (enforceSlotPositions && i == 0 && !"carousel-cover".equals(template.key())) {
        violations.add("the first slide must be carousel-cover, got '" + template.key() + "'");
      }
      if (enforceSlotPositions && i > 0 && "carousel-cover".equals(template.key())) {
        violations.add(position + ": carousel-cover is only valid as the first slide");
      }
      if (enforceSlotPositions && "carousel-cta".equals(template.key()) && i != count - 1) {
        violations.add(position + ": carousel-cta is only valid as the last slide");
      }
      fieldViolations(template, slide.fields(), position + ": ", violations);
    }
    if (brief.hashtags().size() > MAX_HASHTAGS) {
      violations.add("there are " + brief.hashtags().size() + " hashtags; the maximum is "
          + MAX_HASHTAGS);
    }
    int published = brief.publishedCaption().length();
    if (published > CAPTION_LIMIT) {
      violations.add("the caption plus hashtags is " + published
          + " characters; Instagram's limit is " + CAPTION_LIMIT);
    }
    return violations;
  }

  /** The AI-design deck's rules. Unlike {@link #carouselViolations}, there is no fixed
   *  structure to police — every slide is the same free-form {@code ai-design} template, whose
   *  {@code design_brief} is a composition instruction for an image model rather than a slot on
   *  one of our artboards — so there is no cover-first, no CTA-last-once, and no per-slide
   *  template choice to validate. What remains is the shared bounds: slide count, the {@code
   *  ai-design} field limits on every slide, and the hashtag/caption ceilings. {@code minSlides}
   *  and {@code maxSlides} mirror {@link #carouselViolations}'s caller-supplied bound: 2..{@link
   *  #MAX_SLIDES} for a fresh AI carousel, exactly 1..1 for a single AI-designed post (internally
   *  a one-slide deck, like every other shape here) — a single must not be accepted, paid for,
   *  and published as a carousel. */
  public static List<String> aiViolations(CarouselBrief brief, int minSlides, int maxSlides) {
    List<String> violations = new ArrayList<>();
    int count = brief.slides().size();
    if (count < minSlides || count > maxSlides) {
      violations.add(countBoundsMessage(minSlides, maxSlides, count));
      return violations;
    }
    InstagramTemplate aiDesign = InstagramTemplates.byKey("ai-design").orElseThrow();
    for (int i = 0; i < count; i++) {
      CarouselBrief.SlideCopy slide = brief.slides().get(i);
      String position = "slide " + (i + 1);
      if (!"ai-design".equals(slide.templateKey())) {
        violations.add(position + ": template_key must be 'ai-design', got '"
            + slide.templateKey() + "'");
        continue;
      }
      fieldViolations(aiDesign, slide.fields(), position + ": ", violations);
    }
    if (brief.hashtags().size() > MAX_HASHTAGS) {
      violations.add("there are " + brief.hashtags().size() + " hashtags; the maximum is "
          + MAX_HASHTAGS);
    }
    int published = brief.publishedCaption().length();
    if (published > CAPTION_LIMIT) {
      violations.add("the caption plus hashtags is " + published
          + " characters; Instagram's limit is " + CAPTION_LIMIT);
    }
    return violations;
  }

  /** The slide-count violation message for {@link #aiViolations}, worded from the actual bounds
   *  rather than always saying "carousel" — this string is fed back to the model verbatim on
   *  retry and shown to owners, so a single AI post's exactly-one floor must read as a floor, not
   *  a carousel range that happens to start and end at 1. */
  private static String countBoundsMessage(int minSlides, int maxSlides, int count) {
    if (minSlides == 1 && maxSlides == 1) {
      return "a single AI post needs exactly 1 slide, got " + count;
    }
    return "an AI carousel needs between " + minSlides + " and " + maxSlides
        + " slides, got " + count;
  }

  /** The per-field checks shared by the single and carousel paths; {@code prefix} names the
   *  slide in carousel messages and is empty for singles. */
  private static void fieldViolations(
      InstagramTemplate template, Map<String, String> fields, String prefix,
      List<String> violations) {
    for (TemplateField field : template.fields()) {
      String value = fields.get(field.name());
      if (value == null || value.isBlank()) {
        if (field.required()) {
          violations.add(prefix + "field '" + field.name() + "' is required and was empty");
        }
        continue;
      }
      if (value.length() > field.maxChars()) {
        violations.add(prefix + "field '" + field.name() + "' is " + value.length()
            + " characters; the maximum is " + field.maxChars());
      }
    }
    for (String name : fields.keySet()) {
      if (template.field(name).isEmpty()) {
        violations.add(prefix + "field '" + name + "' is not part of template '"
            + template.key() + "'");
      }
    }
  }
}
