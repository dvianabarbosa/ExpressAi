package com.expressai.external.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.WabaLookupException;
import com.expressai.application.port.out.WabaPhoneNumberDirectory.WabaPhoneNumber;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class GraphApiWabaPhoneNumberDirectoryTest {

  private static final String URL = "https://graph.facebook.test/v23.0/WABA_1/phone_numbers"
      + "?fields=id,display_phone_number,verified_name,is_on_biz_app&limit=100";

  private MockRestServiceServer server;
  private GraphApiWabaPhoneNumberDirectory directory;

  @BeforeEach
  void setUp() {
    RestTemplate template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://graph.facebook.test")
        .defaultHeader("Authorization", "Bearer waba-test-token")
        .requestFactory(template.getRequestFactory())
        .build();
    directory = new GraphApiWabaPhoneNumberDirectory(client, "v23.0", new ObjectMapper());
  }

  @Test
  void listsTheWabasNumbers() {
    server.expect(requestTo(URL))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer waba-test-token"))
        .andRespond(withSuccess("""
            {"data":[
              {"id":"PNID_1","display_phone_number":"+34 600 00 00 93",
               "verified_name":"DemoShop","is_on_biz_app":true},
              {"id":"PNID_2","display_phone_number":"+34 600 00 00 00","verified_name":"Other"}
            ],"paging":{"cursors":{}}}""", MediaType.APPLICATION_JSON));

    List<WabaPhoneNumber> numbers = directory.listPhoneNumbers("WABA_1");

    assertThat(numbers).containsExactly(
        new WabaPhoneNumber("PNID_1", "+34 600 00 00 93", "DemoShop", true),
        new WabaPhoneNumber("PNID_2", "+34 600 00 00 00", "Other", false));
    server.verify();
  }

  @Test
  void aWabaNoLongerSharedSurfacesMetasMessage() {
    server.expect(requestTo(URL))
        .andRespond(withStatus(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\":{\"message\":\"Unsupported get request. Object with ID 'WABA_1'"
                + " does not exist\",\"code\":100,\"error_subcode\":33}}"));

    assertThatThrownBy(() -> directory.listPhoneNumbers("WABA_1"))
        .isInstanceOf(WabaLookupException.class)
        .hasMessageContaining("Unsupported get request");
  }
}
