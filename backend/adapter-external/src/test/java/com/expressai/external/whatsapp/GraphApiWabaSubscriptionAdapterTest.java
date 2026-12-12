package com.expressai.external.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class GraphApiWabaSubscriptionAdapterTest {

  private static final String API_VERSION = "v21.0";
  // What Graph actually sends for GET subscribed_apps (prod, 2026-10-22).
  private static final MediaType GRAPH_JS = MediaType.parseMediaType("text/javascript;charset=UTF-8");

  private RestTemplate template;
  private MockRestServiceServer server;

  private GraphApiWabaSubscriptionAdapter adapter(String overrideUrl, String verifyToken) {
    return adapter(overrideUrl, verifyToken, "");
  }

  private GraphApiWabaSubscriptionAdapter adapter(
      String overrideUrl, String verifyToken, String appId) {
    template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://graph.facebook.test")
        .requestFactory(template.getRequestFactory())
        .build();
    return new GraphApiWabaSubscriptionAdapter(
        client, API_VERSION, overrideUrl, verifyToken, appId, new ObjectMapper());
  }

  @Test
  void subscribeWithoutOverride_postsPlainSubscribedApps() {
    GraphApiWabaSubscriptionAdapter gateway = adapter("", "tok");

    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/subscribed_apps"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

    gateway.subscribeApp("WABA_1");
    server.verify();
  }

  @Test
  void subscribeWithOverride_sendsCallbackUriAndVerifyToken() {
    GraphApiWabaSubscriptionAdapter gateway =
        adapter("https://hrapp.expressai.bot/api/webhooks/whatsapp", "tok");

    server.expect(requestTo(
            "https://graph.facebook.test/v21.0/WABA_1/subscribed_apps"
                + "?override_callback_uri=https%3A%2F%2Fhrapp.expressai.bot%2Fapi%2Fwebhooks%2Fwhatsapp"
                + "&verify_token=tok"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

    gateway.subscribeApp("WABA_1");
    server.verify();
  }

  @Test
  void unsubscribe_deletesSubscribedApps() {
    GraphApiWabaSubscriptionAdapter gateway =
        adapter("https://hrapp.expressai.bot/api/webhooks/whatsapp", "tok");

    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/subscribed_apps"))
        .andExpect(method(HttpMethod.DELETE))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

    gateway.unsubscribeApp("WABA_1");
    server.verify();
  }

  @Test
  void isAppSubscribed_falseOnEmptyData() {
    GraphApiWabaSubscriptionAdapter gateway = adapter("", "tok", "APP_1");

    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/subscribed_apps"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess("{\"data\":[]}", GRAPH_JS));

    assertThat(gateway.isAppSubscribed("WABA_1")).isFalse();
    server.verify();
  }

  @Test
  void isAppSubscribed_matchesOurAppId() {
    GraphApiWabaSubscriptionAdapter gateway = adapter("", "tok", "APP_1");
    String body = "{\"data\":[{\"whatsapp_business_api_data\":"
        + "{\"id\":\"APP_1\",\"name\":\"ExpressAi\"}}]}";

    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/subscribed_apps"))
        .andRespond(withSuccess(body, GRAPH_JS));

    assertThat(gateway.isAppSubscribed("WABA_1")).isTrue();
  }

  @Test
  void isAppSubscribed_falseWhenOnlyAnotherAppIsSubscribed() {
    GraphApiWabaSubscriptionAdapter gateway = adapter("", "tok", "APP_1");
    String body = "{\"data\":[{\"whatsapp_business_api_data\":{\"id\":\"OTHER_APP\"}}]}";

    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/subscribed_apps"))
        .andRespond(withSuccess(body, GRAPH_JS));

    assertThat(gateway.isAppSubscribed("WABA_1")).isFalse();
  }

  @Test
  void isAppSubscribed_anyAppCountsWithoutConfiguredAppId() {
    GraphApiWabaSubscriptionAdapter gateway = adapter("", "tok", "");
    String body = "{\"data\":[{\"whatsapp_business_api_data\":{\"id\":\"SOME_APP\"}}]}";

    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/subscribed_apps"))
        .andRespond(withSuccess(body, GRAPH_JS));

    assertThat(gateway.isAppSubscribed("WABA_1")).isTrue();
  }
}
