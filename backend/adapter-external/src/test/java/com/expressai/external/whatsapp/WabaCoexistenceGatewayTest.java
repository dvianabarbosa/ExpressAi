package com.expressai.external.whatsapp;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.CoexistenceSyncException;
import com.expressai.application.port.out.WhatsappCoexistenceGateway;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class WabaCoexistenceGatewayTest {

  private MockRestServiceServer server;
  private WhatsappCoexistenceGateway gateway;

  @BeforeEach
  void setUp() {
    RestTemplate template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://graph.facebook.test")
        .defaultHeader("Authorization", "Bearer waba-test-token")
        .requestFactory(template.getRequestFactory())
        .build();
    gateway = new WabaCoexistenceGateway(client, "v23.0", new ObjectMapper());
  }

  @Test
  void requestContactSyncPostsTheSmbAppDataBody() {
    server.expect(requestTo("https://graph.facebook.test/v23.0/PNID_1/smb_app_data"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer waba-test-token"))
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.messaging_product").value("whatsapp"))
        .andExpect(jsonPath("$.sync_type").value("smb_app_state_sync"))
        .andRespond(withSuccess("{\"messaging_product\":\"whatsapp\",\"request_id\":\"r1\"}",
            MediaType.APPLICATION_JSON));

    gateway.requestContactSync("PNID_1");

    server.verify();
  }

  @Test
  void refusalSurfacesMetasMessage() {
    server.expect(requestTo("https://graph.facebook.test/v23.0/PNID_1/smb_app_data"))
        .andRespond(withStatus(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\":{\"message\":\"(#100) Contact sync already performed\",\"code\":100}}"));

    assertThatThrownBy(() -> gateway.requestContactSync("PNID_1"))
        .isInstanceOf(CoexistenceSyncException.class)
        .hasMessageContaining("Contact sync already performed");
  }
}
