package com.expressai.external.instagram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.InstagramGateway.RecentMedia;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class GraphInstagramGatewayTest {

  private static final String API_VERSION = "v23.0";
  private static final String IMAGE = "https://cdn.test/menu.jpg";
  private static final String CONTAINER_URI =
      "https://graph.instagram.test/v23.0/me/media"
          + "?image_url=https%3A%2F%2Fcdn.test%2Fmenu.jpg&caption=hola";
  private static final String STATUS_URI =
      "https://graph.instagram.test/v23.0/CONTAINER_1?fields=status_code";

  private MockRestServiceServer server;
  private GraphInstagramGateway gateway;

  @BeforeEach
  void setUp() {
    RestTemplate template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://graph.instagram.test")
        .requestFactory(template.getRequestFactory())
        .build();
    // Zero poll interval: the waiting itself is Meta's concern, not this test's.
    gateway = new GraphInstagramGateway(client, API_VERSION, 0L, 3, 0L);
  }

  private void expectContainerCreated() {
    server.expect(requestTo(CONTAINER_URI))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer TOKEN"))
        .andRespond(withSuccess("{\"id\":\"CONTAINER_1\"}", MediaType.APPLICATION_JSON));
  }

  private void expectStatus(String statusCode) {
    server.expect(requestTo(STATUS_URI))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"status_code\":\"" + statusCode + "\"}", MediaType.APPLICATION_JSON));
  }

  @Test
  void publishImageWaitsForTheContainerToFinishBeforePublishing() {
    expectContainerCreated();
    expectStatus("IN_PROGRESS");
    expectStatus("FINISHED");
    server.expect(requestTo(
            "https://graph.instagram.test/v23.0/me/media_publish?creation_id=CONTAINER_1"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer TOKEN"))
        .andRespond(withSuccess("{\"id\":\"MEDIA_9\"}", MediaType.APPLICATION_JSON));

    String mediaId = gateway.publishImage("TOKEN", IMAGE, "hola");

    assertThat(mediaId).isEqualTo("MEDIA_9");
    server.verify();
  }

  @Test
  void publishImageFailsWhenTheContainerReportsAnError() {
    expectContainerCreated();
    expectStatus("ERROR");

    assertThatThrownBy(() -> gateway.publishImage("TOKEN", IMAGE, "hola"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ERROR");

    server.verify();
  }

  @Test
  void publishImageGivesUpWhenTheContainerNeverFinishes() {
    expectContainerCreated();
    expectStatus("IN_PROGRESS");
    expectStatus("IN_PROGRESS");
    expectStatus("IN_PROGRESS");

    assertThatThrownBy(() -> gateway.publishImage("TOKEN", IMAGE, "hola"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not ready");

    server.verify();
  }

  @Test
  void publishImageWhenContainerHasNoIdFailsWithoutPolling() {
    server.expect(requestTo(CONTAINER_URI))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> gateway.publishImage("TOKEN", IMAGE, "hola"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("container");

    server.verify();
  }

  @Test
  void publishCarouselCreatesItemContainersThenParentThenPublishes() {
    server.expect(requestTo(
            "https://graph.instagram.test/v23.0/me/media"
                + "?image_url=https%3A%2F%2Fs3%2Fa.jpg&is_carousel_item=true"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer TOKEN"))
        .andRespond(withSuccess("{\"id\":\"ITEM_1\"}", MediaType.APPLICATION_JSON));
    server.expect(requestTo("https://graph.instagram.test/v23.0/ITEM_1?fields=status_code"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess("{\"status_code\":\"FINISHED\"}", MediaType.APPLICATION_JSON));

    server.expect(requestTo(
            "https://graph.instagram.test/v23.0/me/media"
                + "?image_url=https%3A%2F%2Fs3%2Fb.jpg&is_carousel_item=true"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer TOKEN"))
        .andRespond(withSuccess("{\"id\":\"ITEM_2\"}", MediaType.APPLICATION_JSON));
    server.expect(requestTo("https://graph.instagram.test/v23.0/ITEM_2?fields=status_code"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess("{\"status_code\":\"FINISHED\"}", MediaType.APPLICATION_JSON));

    server.expect(requestTo(
            "https://graph.instagram.test/v23.0/me/media"
                + "?media_type=CAROUSEL&children=ITEM_1%2CITEM_2&caption=caption%20text"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer TOKEN"))
        .andRespond(withSuccess("{\"id\":\"PARENT_1\"}", MediaType.APPLICATION_JSON));
    server.expect(requestTo("https://graph.instagram.test/v23.0/PARENT_1?fields=status_code"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess("{\"status_code\":\"FINISHED\"}", MediaType.APPLICATION_JSON));

    server.expect(requestTo(
            "https://graph.instagram.test/v23.0/me/media_publish?creation_id=PARENT_1"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer TOKEN"))
        .andRespond(withSuccess("{\"id\":\"published-id\"}", MediaType.APPLICATION_JSON));

    String mediaId = gateway.publishCarousel(
        "TOKEN", List.of("https://s3/a.jpg", "https://s3/b.jpg"), "caption text");

    assertThat(mediaId).isEqualTo("published-id");
    server.verify();
  }

  @Test
  void aFailedItemContainerAbortsBeforeTheParentIsCreated() {
    server.expect(requestTo(
            "https://graph.instagram.test/v23.0/me/media"
                + "?image_url=https%3A%2F%2Fs3%2Fa.jpg&is_carousel_item=true"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess("{\"id\":\"ITEM_1\"}", MediaType.APPLICATION_JSON));
    server.expect(requestTo("https://graph.instagram.test/v23.0/ITEM_1?fields=status_code"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess("{\"status_code\":\"ERROR\"}", MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> gateway.publishCarousel(
            "TOKEN", List.of("https://s3/a.jpg", "https://s3/b.jpg"), "caption text"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ERROR");

    // No expectation was ever set up for a media_type=CAROUSEL parent-container request, nor for
    // the second item container — a stray call to either would surface as an unmatched-request
    // AssertionError from the mock server, not the IllegalStateException asserted above.
    server.verify();
  }

  @Test
  void fetchRecentMediaReturnsTheAccountsMediaNewestFirst() {
    server.expect(requestTo(
            "https://graph.instagram.test/v23.0/me/media"
                + "?fields=id,media_type,media_url,thumbnail_url,timestamp&limit=8"))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer TOKEN"))
        .andRespond(withSuccess(
            "{\"data\":["
                + "{\"id\":\"M2\",\"media_type\":\"IMAGE\","
                + "\"media_url\":\"https://cdn.test/m2.jpg\","
                + "\"timestamp\":\"2026-08-20T10:00:00+0000\"},"
                + "{\"id\":\"M1\",\"media_type\":\"CAROUSEL_ALBUM\","
                + "\"media_url\":\"https://cdn.test/m1.jpg\","
                + "\"timestamp\":\"2026-08-19T10:00:00+0000\"}]}",
            MediaType.APPLICATION_JSON));

    List<RecentMedia> media = gateway.fetchRecentMedia("TOKEN", 8);

    assertThat(media).containsExactly(
        new RecentMedia("M2", "https://cdn.test/m2.jpg", Instant.parse("2026-08-20T10:00:00Z")),
        new RecentMedia("M1", "https://cdn.test/m1.jpg", Instant.parse("2026-08-19T10:00:00Z")));
    server.verify();
  }

  @Test
  void fetchRecentMediaUsesTheThumbnailForAVideoRatherThanTheMp4() {
    // media_url on a VIDEO (a Reel) is the MP4 itself. The grid puts this straight into an <img>,
    // so any owner with Reels — most of them — would get broken cells.
    server.expect(requestTo(
            "https://graph.instagram.test/v23.0/me/media"
                + "?fields=id,media_type,media_url,thumbnail_url,timestamp&limit=8"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":["
                + "{\"id\":\"R1\",\"media_type\":\"VIDEO\","
                + "\"media_url\":\"https://cdn.test/reel.mp4\","
                + "\"thumbnail_url\":\"https://cdn.test/reel-poster.jpg\","
                + "\"timestamp\":\"2026-08-21T10:00:00+0000\"}]}",
            MediaType.APPLICATION_JSON));

    List<RecentMedia> media = gateway.fetchRecentMedia("TOKEN", 8);

    assertThat(media).containsExactly(new RecentMedia(
        "R1", "https://cdn.test/reel-poster.jpg", Instant.parse("2026-08-21T10:00:00Z")));
    server.verify();
  }

  @Test
  void fetchRecentMediaDropsAnItemWithNothingRenderable() {
    // A VIDEO with no thumbnail_url (Meta occasionally omits it while a Reel is still
    // processing) has no still frame at all — a dropped cell beats a broken one.
    server.expect(requestTo(
            "https://graph.instagram.test/v23.0/me/media"
                + "?fields=id,media_type,media_url,thumbnail_url,timestamp&limit=8"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":["
                + "{\"id\":\"R2\",\"media_type\":\"VIDEO\","
                + "\"timestamp\":\"2026-08-21T10:00:00+0000\"},"
                + "{\"id\":\"M3\",\"media_type\":\"IMAGE\","
                + "\"media_url\":\"https://cdn.test/m3.jpg\","
                + "\"timestamp\":\"2026-08-20T10:00:00+0000\"}]}",
            MediaType.APPLICATION_JSON));

    List<RecentMedia> media = gateway.fetchRecentMedia("TOKEN", 8);

    assertThat(media).containsExactly(new RecentMedia(
        "M3", "https://cdn.test/m3.jpg", Instant.parse("2026-08-20T10:00:00Z")));
    server.verify();
  }

  @Test
  void fetchRecentMediaIsBestEffortAndReturnsEmptyOnFailure() {
    server.expect(requestTo(
            "https://graph.instagram.test/v23.0/me/media"
                + "?fields=id,media_type,media_url,thumbnail_url,timestamp&limit=8"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withServerError());

    List<RecentMedia> media = gateway.fetchRecentMedia("TOKEN", 8);

    assertThat(media).isEmpty();
    server.verify();
  }

  private static final String TRANSIENT_BODY =
      "{\"error\":{\"message\":\"An unexpected error has occurred. Please retry your request"
          + " later.\",\"type\":\"OAuthException\",\"is_transient\": true,\"code\":2}}";

  private static final String NON_TRANSIENT_BODY =
      "{\"error\":{\"message\":\"Unsupported request\",\"type\":\"OAuthException\","
          + "\"is_transient\": false,\"code\":100}}";

  @Test
  void aTransientMetaErrorOnTheContainerIsRetriedOnceAndSucceeds() {
    server.expect(requestTo(CONTAINER_URI)).andExpect(method(HttpMethod.POST))
        .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR)
            .contentType(MediaType.APPLICATION_JSON).body(TRANSIENT_BODY));
    server.expect(requestTo(CONTAINER_URI)).andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess("{\"id\":\"CONTAINER_1\"}", MediaType.APPLICATION_JSON));
    expectStatus("FINISHED");
    server.expect(requestTo(
            "https://graph.instagram.test/v23.0/me/media_publish?creation_id=CONTAINER_1"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess("{\"id\":\"MEDIA_1\"}", MediaType.APPLICATION_JSON));

    assertThat(gateway.publishImage("token", IMAGE, "hola")).isEqualTo("MEDIA_1");
    server.verify();
  }

  @Test
  void aNonTransientMetaErrorIsNotRetried() {
    server.expect(requestTo(CONTAINER_URI)).andExpect(method(HttpMethod.POST))
        .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR)
            .contentType(MediaType.APPLICATION_JSON).body(NON_TRANSIENT_BODY));

    assertThatThrownBy(() -> gateway.publishImage("token", IMAGE, "hola"))
        .hasMessageContaining("Unsupported request");
    server.verify(); // an unexpected second container POST would fail the ordered mock
  }

  @Test
  void aTransientErrorTwiceRunningGivesUp() {
    server.expect(requestTo(CONTAINER_URI)).andExpect(method(HttpMethod.POST))
        .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR)
            .contentType(MediaType.APPLICATION_JSON).body(TRANSIENT_BODY));
    server.expect(requestTo(CONTAINER_URI)).andExpect(method(HttpMethod.POST))
        .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR)
            .contentType(MediaType.APPLICATION_JSON).body(TRANSIENT_BODY));

    assertThatThrownBy(() -> gateway.publishImage("token", IMAGE, "hola"))
        .hasMessageContaining("is_transient");
    server.verify();
  }
}
