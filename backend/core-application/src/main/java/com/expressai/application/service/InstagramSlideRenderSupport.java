package com.expressai.application.service;

import com.expressai.application.port.out.ImageGenerationGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.instagram.InstagramTemplates;
import com.expressai.domain.valuetype.BrandColors;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Render-time helpers shared by every path that turns a Lab post's brief into pixels: the
 *  asynchronous generation pipeline ({@link InstagramGenerationWorker}) and the owner-triggered
 *  per-slide photo paths ({@link ReplaceSlidePhotoService}, {@link RegenerateSlidePhotoService}),
 *  and the deck editor ({@link EditInstagramPostService}). Pulled out once these grew a second
 *  and third caller, so the palette-to-hex steer, the page-numbering rule, and the brand-colour
 *  map can never drift into disagreeing copies. */
final class InstagramSlideRenderSupport {

  private InstagramSlideRenderSupport() {}

  /** {@code data:image/<subtype>;base64,<data>} — the shape a bot's avatar is stored in when it
   *  came from a dashboard upload (the WhatsApp profile sync adapter uses the same shape, for the
   *  same reason: an owner-supplied avatar URL is never fetched from here, only bytes a data URL
   *  already carries). Group 1 is the MIME subtype, group 2 the base64 payload. */
  private static final Pattern AVATAR_DATA_URL =
      Pattern.compile("^data:image/([\\w.+-]+);base64,(.+)$");

  /** Subtypes the image model can actually accept as a reference image. Deliberately narrower
   *  than "any image/*": an svg avatar (or any other subtype outside this list) is not a raster
   *  the model can consume, and letting it through would fail every AI generation for that bot
   *  rather than just skipping the logo steer. */
  private static final java.util.Set<String> SUPPORTED_AVATAR_SUBTYPES =
      java.util.Set.of("png", "jpeg", "jpg", "webp");

  /** The bot's avatar as a reference image for the AI design gateway — the logo mark every
   *  AI-designed slide is steered to keep. Null when the bot has no avatar, when it is a plain
   *  URL rather than an uploaded data URL (this pipeline hands bytes to the image model, never a
   *  URL for it to fetch), or when the subtype is not one the image model accepts (e.g. svg) —
   *  in every such case the AI generation proceeds without a logo steer rather than failing. */
  static ImageGenerationGateway.InputImage avatarInput(Bot bot) {
    String avatarUrl = bot.avatarUrl().orElse(null);
    if (avatarUrl == null) {
      return null;
    }
    Matcher matcher = AVATAR_DATA_URL.matcher(avatarUrl);
    if (!matcher.matches()) {
      return null;
    }
    String subtype = matcher.group(1).toLowerCase(java.util.Locale.ROOT);
    if (!SUPPORTED_AVATAR_SUBTYPES.contains(subtype)) {
      return null;
    }
    byte[] bytes;
    try {
      bytes = Base64.getMimeDecoder().decode(matcher.group(2));
    } catch (IllegalArgumentException ex) {
      return null;
    }
    return new ImageGenerationGateway.InputImage(bytes, "image/" + subtype);
  }

  /** The defining hexes of each preset palette, handed to the image model so an illustration is
   *  tonally at home on the artboard it will sit behind. Two or three colours each: the canvas
   *  and the accent are what a viewer reads as "the palette", and listing more only muddies the
   *  steer. Deliberately duplicated from the artboards' CSS rather than derived from it — the
   *  artboards live in the web container, and the value here is a prompt hint, not a rendered
   *  colour: a drift costs a slightly off-tone illustration, never a broken render. */
  private static final Map<String, List<String>> PRESET_PALETTE_HEXES = Map.of(
      InstagramTemplates.PALETTE_SIGNAL_GREEN, List.of("#25D366", "#052e16"),
      InstagramTemplates.PALETTE_ZINC_DARK, List.of("#09090b", "#25D366"),
      InstagramTemplates.PALETTE_PAPER_LIGHT, List.of("#ffffff", "#25D366"),
      InstagramTemplates.PALETTE_TERRACOTTA, List.of("#9a3412", "#fdba74"),
      InstagramTemplates.PALETTE_CREAM, List.of("#f7f2e7", "#b45309"),
      InstagramTemplates.PALETTE_DEEP_BLUE, List.of("#0f172a", "#38bdf8"));

  /** The palette's defining hexes, for the image model to harmonise with. Empty for a palette
   *  nothing knows (or a brand palette on a bot with no colours configured) — the gateway's own
   *  guardrails still produce a usable illustration without a colour steer. */
  static List<String> paletteHexesFor(String palette, Bot bot) {
    if (InstagramTemplates.PALETTE_BRAND.equals(palette)) {
      return bot.brandColors()
          .map(colors -> List.of(colors.background(), colors.text(), colors.accent()))
          .orElseGet(List::of);
    }
    return PRESET_PALETTE_HEXES.getOrDefault(palette, List.of());
  }

  /** Whether the renderer draws an "n/of" marker on this artboard. Only the numbered carousel
   *  slides carry one — the cover and the closing CTA are not "2 of 6" of anything. */
  static boolean declaresPageNumber(String templateKey) {
    return "carousel-item".equals(templateKey) || "carousel-photo-item".equals(templateKey);
  }

  /** The photo the artboard draws, inlined. Chromium renders inside the web container with no
   *  credentials of its own, so the bytes travel with the request rather than as a URL it would
   *  have to fetch. */
  static String dataUrl(String mimeType, byte[] bytes) {
    return "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(bytes);
  }

  static String extensionFor(String mimeType) {
    return "image/jpeg".equals(mimeType) ? "jpg" : "png";
  }

  /** The inverse of {@link #extensionFor}: the content type a stored photo key declares through
   *  its extension. Needed by {@link EditInstagramPostService}, which re-renders from a photo
   *  already in the store and so never saw the bytes' own content type — the key is the only
   *  record of it. PNG is the fallback for the same reason {@link #normalizeMime} makes it the
   *  default on the way in. */
  static String mimeForKey(String key) {
    return key != null && key.endsWith(".jpg") ? "image/jpeg" : "image/png";
  }

  /** PNG unless the caller says JPEG — the store needs a content type and the key needs an
   *  extension, and an image with neither is not worth failing over. */
  static String normalizeMime(String mimeType) {
    return mimeType == null || mimeType.isBlank() ? "image/png" : mimeType;
  }

  /** The only strings an AI-designed slide's image is allowed to render: the non-blank headline,
   *  body and price, in that order, followed by the slide's {@code scene_text} micro-copy — the
   *  newline-joined vignette lines (a chat exchange, a day label) fanned back out one string per
   *  line, so each renders as its own piece of small supporting text. Never {@code design_brief}
   *  — that is the composition steer handed separately as the request's {@code brief}, not text
   *  to draw on the poster. Shared by every path that builds an {@code ImageRequest} from a
   *  slide's fields — {@link InstagramGenerationWorker}, {@link EditInstagramPostService} and
   *  {@link RegenerateSlideDesignService} each had their own copy of this before it moved here;
   *  a caller holding a slide object rather than a bare map passes {@code slide.fields()}. */
  static List<String> exactTextOf(Map<String, String> fields) {
    List<String> text = new ArrayList<>();
    for (String name : List.of("headline", "body", "price")) {
      String value = fields.get(name);
      if (value != null && !value.isBlank()) {
        text.add(value);
      }
    }
    String sceneText = fields.get("scene_text");
    if (sceneText != null && !sceneText.isBlank()) {
      for (String line : sceneText.split("\n")) {
        if (!line.isBlank()) {
          text.add(line.trim());
        }
      }
    }
    return text;
  }

  /** Brand colours for a render call: only when the chosen palette IS the brand palette, and as
   *  the strict three-key map the web container's route validates. */
  static Map<String, String> brandColorsFor(String palette, Bot bot) {
    if (!InstagramTemplates.PALETTE_BRAND.equals(palette)) {
      return null;
    }
    BrandColors colors = bot.brandColors().orElseThrow(() -> new IllegalArgumentException(
        "the brand palette needs brand colours configured in the bot's settings"));
    Map<String, String> map = new LinkedHashMap<>();
    map.put("background", colors.background());
    map.put("text", colors.text());
    map.put("accent", colors.accent());
    return map;
  }
}
