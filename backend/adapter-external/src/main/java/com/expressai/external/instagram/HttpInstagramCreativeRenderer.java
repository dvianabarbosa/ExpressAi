package com.expressai.external.instagram;

import com.expressai.application.port.out.InstagramCreativeRenderer;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Calls the Next.js web container's internal render endpoint — the seam between the Java
 *  backend and the Chromium-based artboard renderer that actually lives there.
 *
 *  <p>The two containers share a network namespace, so this hits {@code localhost:3001}
 *  directly; the shared secret in {@code x-expressai-render-secret} is what keeps that reachable
 *  path from being an open door (nginx also denies it from the internet, belt-and-braces). */
@Component
public class HttpInstagramCreativeRenderer implements InstagramCreativeRenderer {

  private static final String SECRET_HEADER = "x-expressai-render-secret";

  private final RestClient renderClient;
  private final String renderSecret;
  private final boolean enabled;

  public HttpInstagramCreativeRenderer(
      RestClient instagramRenderRestClient,
      @Value("${expressai.instagram-lab.render-secret:}") String renderSecret,
      @Value("${expressai.features.instagram-lab-enabled:false}") boolean enabled) {
    this.renderClient = instagramRenderRestClient;
    this.renderSecret = renderSecret;
    this.enabled = enabled;
  }

  @Override
  public byte[] renderJpeg(RenderRequest request) {
    // The kill switch lives here, on the one call that actually launches Chromium, rather than on
    // the endpoints that might. That is what lets a caption-only edit keep working while the switch
    // is off: it never reaches this method, because it has no image to redraw.
    if (!enabled) {
      throw new IllegalStateException(
          "Instagram Lab rendering is currently switched off"
              + " (expressai.features.instagram-lab-enabled).");
    }
    byte[] body;
    try {
      body = renderClient
          .post()
          .header(SECRET_HEADER, renderSecret)
          .accept(MediaType.IMAGE_JPEG)
          .body(toPayload(request))
          .retrieve()
          .body(byte[].class);
    } catch (RestClientException e) {
      // RestClient throws its own exception hierarchy on non-2xx (and never leaks the secret
      // header) — normalize to IllegalStateException so callers have one failure type to handle.
      throw new IllegalStateException("[Instagram Lab] render call failed: " + e.getMessage(), e);
    }
    // A null or empty body slips past retrieve() as a "successful" 200: without this check the
    // caller would upload a 0-byte object to S3 and Meta would reject it much later with a far
    // less useful message than this one.
    if (body == null || body.length == 0) {
      throw new IllegalStateException("[Instagram Lab] renderer returned no image bytes");
    }
    return body;
  }

  /** Hand-builds the wire body instead of posting {@code request} as-is: the backend's default
   *  {@code ObjectMapper} has no {@code NON_NULL} inclusion policy (and setting one globally
   *  would change every other gateway's serialization), so a record field posted directly would
   *  emit a literal {@code "avatarDataUrl": null}. The route on the other side treats an explicit
   *  {@code null} as "present but invalid" ({@code null !== undefined} in JS) and 400s — which is
   *  the common case, since most bots have no avatar. Omitting the key when there is no avatar
   *  keeps a missing avatar reading as "absent" on both sides of the contract. */
  private static Map<String, Object> toPayload(RenderRequest request) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("templateKey", request.templateKey());
    payload.put("palette", request.palette());
    payload.put("fields", request.fields());
    if (request.avatarDataUrl() != null) {
      payload.put("avatarDataUrl", request.avatarDataUrl());
    }
    if (request.brandColors() != null) {
      payload.put("brandColors", request.brandColors());
    }
    if (request.pageNumber() != null) {
      Map<String, Object> pageNumber = new LinkedHashMap<>();
      pageNumber.put("n", request.pageNumber().n());
      pageNumber.put("of", request.pageNumber().of());
      payload.put("pageNumber", pageNumber);
    }
    if (request.photoDataUrl() != null) {
      payload.put("photoDataUrl", request.photoDataUrl());
    }
    return payload;
  }
}
