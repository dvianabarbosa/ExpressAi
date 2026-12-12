package com.expressai.application.port.out;

import com.expressai.domain.instagram.CarouselBrief;
import com.expressai.domain.instagram.CreativeBrief;
import java.util.List;

/** Turns what the bot knows into one post's worth of copy.
 *
 *  <p>Deliberately narrow: the model picks a platform-authored template and writes text for its
 *  slots. It never returns markup, so a bad generation is a dull post rather than a broken one. */
public interface InstagramCreativeGateway {

  /** @param todayContext pre-rendered plain text: today's dish and price, opening hours, whether
   *                      a cutoff or vacation window is live. Assembled by the caller so this
   *                      port stays ignorant of the bot's shape.
   *  @param recentHeadlines the last few published headlines, so the model does not rediscover
   *                         Monday's idea on Thursday.
   *  @param contactChannel the bot's actual contact channel — e.g. {@code "WhatsApp +34 600 000
   *                        000"} or {@code "Instagram @examplebiz"} — so a closing CTA slide can
   *                        name a real way to reach the business instead of a generic "contact
   *                        us". Null when the bot has nothing configured to name.
   *  @param designNote the owner's visual steer for an AI-designed post ("minimal, black
   *                    background, big type"), applied to every slide. Null when not given, and
   *                    ignored by the template-mode prompts — an artboard has no composition to
   *                    direct.
   *  @param businessMaterial pre-rendered plain text digest of the bot's knowledge documents and
   *                          enabled services, assembled by the caller (like {@code
   *                          todayContext}) and only when the owner gave no note — it exists so
   *                          the model can find its own angle, not to pad every prompt. Null
   *                          otherwise. */
  record BriefRequest(
      String botName,
      String personality,
      String language,
      String ownerNote,
      String todayContext,
      List<String> recentHeadlines,
      List<String> recentStyles,
      boolean brandPaletteAvailable,
      String contactChannel,
      String designNote,
      String businessMaterial) {

    /** Back-compat for callers from before the design note and business material existed. */
    public BriefRequest(
        String botName,
        String personality,
        String language,
        String ownerNote,
        String todayContext,
        List<String> recentHeadlines,
        List<String> recentStyles,
        boolean brandPaletteAvailable,
        String contactChannel) {
      this(botName, personality, language, ownerNote, todayContext, recentHeadlines,
          recentStyles, brandPaletteAvailable, contactChannel, null, null);
    }

    /** Back-compat for callers from before the contact channel existed. */
    public BriefRequest(
        String botName,
        String personality,
        String language,
        String ownerNote,
        String todayContext,
        List<String> recentHeadlines,
        List<String> recentStyles,
        boolean brandPaletteAvailable) {
      this(botName, personality, language, ownerNote, todayContext, recentHeadlines,
          recentStyles, brandPaletteAvailable, null, null, null);
    }

    /** Back-compat for callers from before style variety and brand palettes existed. */
    public BriefRequest(
        String botName,
        String personality,
        String language,
        String ownerNote,
        String todayContext,
        List<String> recentHeadlines) {
      this(botName, personality, language, ownerNote, todayContext, recentHeadlines,
          List.of(), false, null, null, null);
    }
  }

  /** @throws IllegalStateException when the model breaks the template contract twice running. */
  CreativeBrief generate(BriefRequest request);

  /** Writes a whole carousel: one palette, 3–10 slides (cover first, optional closing CTA), one
   *  caption. Same contract-violation policy as {@link #generate}.
   *  @throws IllegalStateException when the model breaks the deck contract twice running. */
  CarouselBrief generateCarousel(BriefRequest request);

  /** Writes an AI-designed post or carousel: every slide uses the free-form {@code ai-design}
   *  template, whose {@code design_brief} field is a composition instruction handed to an image
   *  model rather than filled into one of our fixed artboards. {@code carousel} selects a full
   *  deck (2+ slides) or a single post (internally a one-slide deck, the same shape {@link
   *  #generate} normalizes to elsewhere in this pipeline). Same one-retry contract-violation
   *  policy as {@link #generate}/{@link #generateCarousel}.
   *  @throws IllegalStateException when the model breaks the ai-design contract twice running. */
  CarouselBrief generateAiDesign(BriefRequest request, boolean carousel);
}
