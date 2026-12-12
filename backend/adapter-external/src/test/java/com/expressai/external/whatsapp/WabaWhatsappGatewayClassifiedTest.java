package com.expressai.external.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.domain.exception.WhatsappSendException;
import com.expressai.domain.valuetype.WhatsappJid;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

/** {@code sendTemplateClassified}: Meta refusals surface with their Graph error code. */
class WabaWhatsappGatewayClassifiedTest {

  private static final String URL = "https://graph.facebook.test/v21.0/PNID/messages";

  private MockRestServiceServer graph;
  private WabaWhatsappGateway gateway;

  @BeforeEach
  void setUp() {
    RestTemplate template = new RestTemplate();
    graph = MockRestServiceServer.bindTo(template).build();
    RestClient client = RestClient.builder().baseUrl("https://graph.facebook.test")
        .requestFactory(template.getRequestFactory()).build();
    gateway = new WabaWhatsappGateway(client, client, "v21.0");
  }

  private String send() {
    return gateway.sendTemplateClassified("PNID", WhatsappJid.of("34611222333@s.whatsapp.net"),
        new TemplateMessage("fl_visit_request", "es", List.of(), List.of("a"),
            List.of("accept:K7QD2M", "decline:K7QD2M")));
  }

  @Test
  void aSuccessfulSendReturnsTheWamidAndCarriesTheButtonPayloads() {
    graph.expect(requestTo(URL))
        .andExpect(content().json("""
            {"type":"template","to":"34611222333","template":{"name":"fl_visit_request",
             "language":{"code":"es"},"components":[
               {"type":"body","parameters":[{"type":"text","text":"a"}]},
               {"type":"button","sub_type":"quick_reply","index":"0",
                "parameters":[{"type":"payload","payload":"accept:K7QD2M"}]},
               {"type":"button","sub_type":"quick_reply","index":"1",
                "parameters":[{"type":"payload","payload":"decline:K7QD2M"}]}]}}"""))
        .andRespond(withSuccess("{\"messages\":[{\"id\":\"wamid.OUT\"}]}", MediaType.APPLICATION_JSON));
    assertThat(send()).isEqualTo("wamid.OUT");
  }

  @ParameterizedTest
  @CsvSource({"400,131026", "404,132001", "400,132000", "429,130429", "401,190", "400,131030"})
  void metaRefusalsCarryTheirGraphCode(int http, int code) {
    graph.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.valueOf(http))
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"error\":{\"message\":\"x\",\"type\":\"OAuthException\",\"code\":" + code
            + ",\"error_data\":{\"details\":\"+34611222333\"}}}"));

    assertThatThrownBy(this::send).isInstanceOfSatisfying(WhatsappSendException.class, e -> {
      assertThat(e.httpStatus()).isEqualTo(http);
      assertThat(e.metaCode()).isEqualTo(code);
      // the Graph body (which can echo the recipient) must not leak into the message
      assertThat(e.getMessage()).doesNotContain("34611222333");
    });
  }

  @Test
  void aServerErrorWithAnUnreadableBodyHasNoMetaCode() {
    graph.expect(requestTo(URL)).andRespond(withServerError().body("<html>oops</html>"));
    assertThatThrownBy(this::send).isInstanceOfSatisfying(WhatsappSendException.class, e -> {
      assertThat(e.httpStatus()).isEqualTo(500);
      assertThat(e.metaCode()).isNull();
    });
  }

  @Test
  void aTransportFailureIsStatusZero() {
    graph.expect(requestTo(URL)).andRespond(request -> { throw new IOException("timed out"); });
    assertThatThrownBy(this::send).isInstanceOfSatisfying(WhatsappSendException.class, e -> {
      assertThat(e.httpStatus()).isZero();
      assertThat(e.metaCode()).isNull();
    });
  }

  @Test
  void metaErrorCodeParsing() {
    assertThat(WabaWhatsappGateway.metaErrorCode("{\"error\":{\"code\":131026}}")).isEqualTo(131026);
    assertThat(WabaWhatsappGateway.metaErrorCode("{\"error\": {\"code\" : 190 }}")).isEqualTo(190);
    assertThat(WabaWhatsappGateway.metaErrorCode("{}")).isNull();
    assertThat(WabaWhatsappGateway.metaErrorCode("")).isNull();
    assertThat(WabaWhatsappGateway.metaErrorCode(null)).isNull();
  }
}
