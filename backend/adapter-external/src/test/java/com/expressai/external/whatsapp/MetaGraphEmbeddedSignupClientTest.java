package com.expressai.external.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.WabaLookupException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class MetaGraphEmbeddedSignupClientTest {

  private static final String URL =
      "https://graph.test/v23.0/WABA_1/phone_numbers?fields=id&limit=100";

  private final RestClient.Builder builder = RestClient.builder();
  private final MockRestServiceServer meta = MockRestServiceServer.bindTo(builder).build();
  private final MetaGraphEmbeddedSignupClient client = new MetaGraphEmbeddedSignupClient(
      "https://graph.test", "v23.0", "app", "secret", builder, new ObjectMapper());

  @Test
  void findsTheNumberOnALaterPageWithTheBusinessToken() {
    meta.expect(requestTo(URL)).andExpect(header("Authorization", "Bearer biz"))
        .andRespond(withSuccess("""
            {"data":[{"id":"P1"}],"paging":{"cursors":{"after":"c1="},"next":"more"}}""",
            MediaType.parseMediaType("text/javascript")));
    meta.expect(requestTo(URL + "&after=c1%3D")).andExpect(header("Authorization", "Bearer biz"))
        .andRespond(withSuccess("""
            {"data":[{"id":"P2"}],"paging":{"cursors":{"after":"c2"}}}""", MediaType.APPLICATION_JSON));
    assertThat(client.grants("biz", "WABA_1", "P2")).isTrue();
    meta.verify();
  }

  @Test
  void anotherNumberIsNotGranted() {
    meta.expect(requestTo(URL)).andRespond(withSuccess("{\"data\":[{\"id\":\"P1\"}]}",
        MediaType.APPLICATION_JSON));
    assertThat(client.grants("biz", "WABA_1", "P2")).isFalse();
  }

  @Test
  void aRefusalStopsTheSignUpWithoutMetasWords() {
    meta.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
        .contentType(MediaType.APPLICATION_JSON).body("{\"error\":{\"message\":\"Object WABA_1\"}}"));
    assertThatThrownBy(() -> client.grants("biz", "WABA_1", "P1"))
        .isInstanceOf(WabaLookupException.class).hasMessageNotContaining("WABA_1");
  }
}
