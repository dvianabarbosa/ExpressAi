package com.expressai.external.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.domain.exception.AssistantConflictException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class GraphManagerProvisioningTest {
  private static final String URL = "https://graph.facebook.test/v23.0/1/phone_numbers"
      + "?fields=id,display_phone_number,is_on_biz_app,platform_type,status&limit=100";
  private MockRestServiceServer server;
  private GraphManagerProvisioning meta;

  @BeforeEach void setUp() {
    RestTemplate template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();
    meta = new GraphManagerProvisioning(RestClient.builder().baseUrl("https://graph.facebook.test")
        .requestFactory(template.getRequestFactory()).build(), "v23.0", new ObjectMapper(), "", "");
  }

  private void answers(String numbers) {
    server.expect(requestTo(URL)).andRespond(
        withSuccess("{\"data\":[" + numbers + "]}", MediaType.APPLICATION_JSON));
  }

  @Test void readsRegisteredNewAndAppNumbers() {
    String row = "{\"id\":\"2\",\"display_phone_number\":\"+34 600 00 00 93\",\"is_on_biz_app\":%s,"
        + "\"platform_type\":\"%s\",\"status\":\"%s\"}";
    answers(row.formatted("false", "CLOUD_API", "CONNECTED"));
    var ready = meta.inspect("1", "2");
    assertThat(ready.digits()).isEqualTo("34600000093");
    assertThat(ready.registered()).isTrue();
    assertThat(ready.onApp()).isFalse();
    server.reset();
    answers(row.formatted("false", "NOT_APPLICABLE", "PENDING"));
    assertThat(meta.inspect("1", "2").registered()).isFalse();
    server.reset();
    answers(row.formatted("true", "CLOUD_API", "CONNECTED"));
    assertThat(meta.inspect("1", "2").onApp()).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "",
      "{\"id\":\"3\",\"display_phone_number\":\"+34600\",\"is_on_biz_app\":false,\"platform_type\":\"CLOUD_API\",\"status\":\"CONNECTED\"}",
      "{\"id\":\"2\",\"display_phone_number\":\"+34600\",\"platform_type\":\"CLOUD_API\",\"status\":\"CONNECTED\"}",
      "{\"id\":\"2\",\"display_phone_number\":\"+34600\",\"is_on_biz_app\":false,\"platform_type\":\"ON_PREMISE\",\"status\":\"CONNECTED\"}",
      "{\"id\":\"2\",\"display_phone_number\":\"+34600\",\"is_on_biz_app\":false,\"platform_type\":\"CLOUD_API\",\"status\":\"BANNED\"}"})
  void anythingUnclearIsRefused(String numbers) {
    answers(numbers);
    assertThatThrownBy(() -> meta.inspect("1", "2")).isInstanceOfSatisfying(
        AssistantConflictException.class, e -> assertThat(e.code()).isEqualTo("manager_unconfirmed"));
  }

  @Test void registersWithThePinAndNeverRepeatsItInAFailure() {
    server.expect(requestTo("https://graph.facebook.test/v23.0/2/register"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{\"messaging_product\":\"whatsapp\",\"pin\":\"135790\"}"))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));
    server.expect(requestTo("https://graph.facebook.test/v23.0/2/register"))
        .andRespond(withServerError().body("pin 135790"));
    meta.register("2", "135790");
    assertThatThrownBy(() -> meta.register("2", "135790"))
        .isInstanceOf(AssistantConflictException.class).hasNoCause()
        .hasMessageNotContaining("135790");
  }
}
