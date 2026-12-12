package com.expressai.application.port.out;

import java.util.Map;

/** Renders a filled template to the 1080x1350 JPEG Instagram will fetch.
 *
 *  <p>The implementation lives in the web container because that is where Chromium and the
 *  artboards are; this port is the seam that keeps the application layer from knowing it. */
public interface InstagramCreativeRenderer {

  record RenderRequest(
      String templateKey, String palette, Map<String, String> fields, String avatarDataUrl,
      Map<String, String> brandColors, PageNumber pageNumber, String photoDataUrl) {

    /** "2/6" on a carousel-item slide, drawn by the renderer so reorders can't go stale. */
    public record PageNumber(int n, int of) {}

    /** Back-compat for callers that don't paginate and carry no illustrated-post photo. */
    public RenderRequest(
        String templateKey, String palette, Map<String, String> fields, String avatarDataUrl,
        Map<String, String> brandColors, PageNumber pageNumber) {
      this(templateKey, palette, fields, avatarDataUrl, brandColors, pageNumber, null);
    }

    /** Back-compat for callers that don't paginate: no page number rides the request. */
    public RenderRequest(
        String templateKey, String palette, Map<String, String> fields, String avatarDataUrl,
        Map<String, String> brandColors) {
      this(templateKey, palette, fields, avatarDataUrl, brandColors, null, null);
    }

    /** Back-compat for preset-palette callers: no brand colours ride the request. */
    public RenderRequest(
        String templateKey, String palette, Map<String, String> fields, String avatarDataUrl) {
      this(templateKey, palette, fields, avatarDataUrl, null, null, null);
    }
  }

  /** @throws IllegalStateException when the renderer errors or hands back nothing usable. */
  byte[] renderJpeg(RenderRequest request);
}
