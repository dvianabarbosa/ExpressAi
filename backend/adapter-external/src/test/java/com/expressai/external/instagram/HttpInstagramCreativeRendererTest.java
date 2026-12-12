package com.expressai.external.instagram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.InstagramCreativeRenderer.RenderRequest;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class HttpInstagramCreativeRendererTest {

  private static final String RENDER_URI = "https://render.test/api/internal/ig/render";
  private static final String SECRET = "shhh-secret";

  private static final RenderRequest REQUEST = new RenderRequest(
      "offer-card", "signal-green", Map.of("headline", "Hola", "body", "Que tal"), null);

  private MockRestServiceServer server;
  private RestClient client;
  private HttpInstagramCreativeRenderer renderer;

  @BeforeEach
  void setUp() {
    RestTemplate template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();
    client = RestClient.builder()
        .baseUrl(RENDER_URI)
        .requestFactory(template.getRequestFactory())
        .build();
    renderer = new HttpInstagramCreativeRenderer(client, SECRET, true);
  }

  @Test
  void the_shared_secret_rides_on_every_render_call() {
    byte[] jpeg = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
    server.expect(requestTo(RENDER_URI))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("x-expressai-render-secret", SECRET))
        .andRespond(withSuccess(jpeg, MediaType.IMAGE_JPEG));

    renderer.renderJpeg(REQUEST);

    server.verify();
  }

  @Test
  void the_returned_bytes_are_handed_back_unchanged() {
    byte[] jpeg = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
    server.expect(requestTo(RENDER_URI))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess(jpeg, MediaType.IMAGE_JPEG));

    assertThat(renderer.renderJpeg(REQUEST)).isEqualTo(jpeg);
  }

  @Test
  void a_non_2xx_from_the_renderer_fails_the_generate_rather_than_returning_empty_bytes() {
    server.expect(requestTo(RENDER_URI))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withServerError());

    assertThatThrownBy(() -> renderer.renderJpeg(REQUEST))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void an_empty_body_is_treated_as_a_failure() {
    server.expect(requestTo(RENDER_URI))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess(new byte[0], MediaType.IMAGE_JPEG));

    assertThatThrownBy(() -> renderer.renderJpeg(REQUEST))
        .isInstanceOf(IllegalStateException.class);
  }

  /** REQUEST carries a null avatarDataUrl, the common case (most bots have no avatar). Jackson's
   *  default inclusion policy would otherwise emit a literal "avatarDataUrl": null, which the web
   *  container's route treats as "present but invalid" and 400s — the real bug this test guards
   *  against. Sending the request as a plain RenderRequest record (no null-dropping) would put
   *  the key back in the JSON and fail this test.
   *
   *  <p>Deliberately NOT using {@code jsonPath("$.avatarDataUrl").doesNotExist()}: per
   *  {@code JsonPathExpectationsHelper}'s own javadoc, "doesNotExist" asserts that a *non-null*
   *  value is absent — a JSON key present with a literal {@code null} passes that assertion too,
   *  which would make this test green even with the bug it exists to catch. Asserting on the raw
   *  body string is the only check that actually distinguishes "key absent" from "key null". */
  @Test
  void a_null_avatar_is_omitted_from_the_wire_body_rather_than_sent_as_json_null() {
    byte[] jpeg = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
    server.expect(requestTo(RENDER_URI))
        .andExpect(method(HttpMethod.POST))
        .andExpect(jsonPath("$.templateKey").value("offer-card"))
        .andExpect(jsonPath("$.palette").value("signal-green"))
        .andExpect(jsonPath("$.fields.headline").value("Hola"))
        .andExpect(jsonPath("$.fields.body").value("Que tal"))
        .andExpect(content().string(not(containsString("avatarDataUrl"))))
        .andRespond(withSuccess(jpeg, MediaType.IMAGE_JPEG));

    renderer.renderJpeg(REQUEST);

    server.verify();
  }

  /** Mirrors {@link #a_null_avatar_is_omitted_from_the_wire_body_rather_than_sent_as_json_null}:
   *  the {@code pageNumber} field is optional on the port, and its presence on the wire must track
   *  whether the caller actually supplied one, not just whether the field exists on the record. */
  @Test
  void pageNumberRidesThePayloadOnlyWhenPresent() {
    byte[] jpeg = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
    server.expect(requestTo(RENDER_URI))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().string(containsString("\"pageNumber\":{\"n\":2,\"of\":6}")))
        .andRespond(withSuccess(jpeg, MediaType.IMAGE_JPEG));
    server.expect(requestTo(RENDER_URI))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().string(not(containsString("pageNumber"))))
        .andRespond(withSuccess(jpeg, MediaType.IMAGE_JPEG));

    renderer.renderJpeg(new RenderRequest(
        "carousel-item", "zinc-dark", Map.of("headline", "h"), null, null,
        new RenderRequest.PageNumber(2, 6)));
    renderer.renderJpeg(REQUEST);

    server.verify();
  }

  /** Mirrors {@link #pageNumberRidesThePayloadOnlyWhenPresent}: photoDataUrl is optional on the
   *  port too, and must ride the wire only when the caller actually supplied one. */
  @Test
  void photoDataUrlRidesThePayloadOnlyWhenPresent() {
    byte[] jpeg = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
    server.expect(requestTo(RENDER_URI))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().string(containsString(
            "\"photoDataUrl\":\"data:image/png;base64,AAAA\"")))
        .andRespond(withSuccess(jpeg, MediaType.IMAGE_JPEG));
    server.expect(requestTo(RENDER_URI))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().string(not(containsString("photoDataUrl"))))
        .andRespond(withSuccess(jpeg, MediaType.IMAGE_JPEG));

    renderer.renderJpeg(new RenderRequest(
        "offer-card", "signal-green", Map.of("headline", "Hola", "body", "Que tal"), null, null,
        null, "data:image/png;base64,AAAA"));
    renderer.renderJpeg(REQUEST);

    server.verify();
  }

  @Test
  void the_kill_switch_refuses_before_any_call_is_made_to_the_renderer() {
    // No server expectation is set: if the switch leaked a request through, MockRestServiceServer
    // would fail on an unexpected call rather than on the assertion below.
    HttpInstagramCreativeRenderer off = new HttpInstagramCreativeRenderer(client, SECRET, false);

    assertThatThrownBy(() -> off.renderJpeg(REQUEST))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("switched off");
    server.verify();
  }
}
