package com.expressai.application.port.out;

import java.util.List;

/** Generates images for an Instagram Lab post: an abstract decorative background behind a
 *  template's own copy (the legacy path), a fully composed poster the model lays out itself, or
 *  an in-place edit of an already-rendered slide.
 *
 *  <p>Deliberately narrow, the same way {@link InstagramCreativeGateway} is: the caller hands
 *  over mood words, a design direction, or an edit instruction — never a raw image prompt — so
 *  the guardrail wording (no invented text, no people, no photorealistic products) always wins
 *  the composition regardless of what the brief says. */
public interface ImageGenerationGateway {

  enum Kind { DECORATIVE, DESIGN, EDIT }

  /** One reference image handed to the model alongside the prompt. */
  record InputImage(byte[] bytes, String mimeType) {}

  /** @param exactText the only strings allowed to appear in the image (DESIGN/EDIT); empty for
   *                   DECORATIVE
   *  @param brief mood words (DECORATIVE) or the design direction (DESIGN); null for EDIT
   *  @param editInstruction the in-place change (EDIT only), composed by the caller from the
   *                         changed fields; null otherwise
   *  @param referenceImages logo mark, previous slide (style chaining), or the current image
   *                         (EDIT) — order preserved on the wire */
  record ImageRequest(Kind kind, List<String> exactText, String brief, String editInstruction,
                      List<String> paletteColors, List<InputImage> referenceImages) {

    /** DECORATIVE compat shape — the legacy photo-template path. */
    public static ImageRequest decorative(String brief, List<String> paletteColors) {
      return new ImageRequest(Kind.DECORATIVE, List.of(), brief, null, paletteColors, List.of());
    }
  }

  record GeneratedImage(byte[] bytes, String mimeType) {}

  /** @throws IllegalStateException on API error, timeout, or a response with no image. */
  GeneratedImage generate(ImageRequest request);

  /** Proofreads a generated poster: which of {@code expected} are missing or misspelled on the
   *  image — image models paint glyphs rather than typeset, and Spanish diacritics are where
   *  they slip. Returns the corrupted subset of {@code expected}; empty means every string
   *  renders correctly — or that the gateway could not tell (verification is fail-open by
   *  contract: a proofread that errors must never fail or delay a generation). */
  List<String> misrenderedText(InputImage image, List<String> expected);
}
