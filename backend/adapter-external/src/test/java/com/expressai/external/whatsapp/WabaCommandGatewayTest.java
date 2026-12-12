package com.expressai.external.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.WhatsappCommandGateway.Command;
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

class WabaCommandGatewayTest {

  private static final String API_VERSION = "v21.0";

  private MockRestServiceServer server;
  private WabaCommandGateway gateway;

  @BeforeEach
  void setUp() {
    RestTemplate template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://graph.facebook.test")
        .defaultHeader("Authorization", "Bearer waba-test-token")
        .requestFactory(template.getRequestFactory())
        .build();
    gateway = new WabaCommandGateway(client, API_VERSION, new ObjectMapper());
  }

  @Test
  void listsTheRegisteredCommandsOfThePhoneNumber() {
    server.expect(requestTo(
            "https://graph.facebook.test/v21.0/PN_1?fields=conversational_automation"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"conversational_automation\":{\"commands\":["
                + "{\"command_name\":\"menu\",\"command_description\":\"lista de menu diario\"},"
                + "{\"command_name\":\"encuesta\",\"command_description\":\"Encuesta de Ana\"}"
                + "],\"enable_welcome_message\":false,\"id\":\"1\"},\"id\":\"PN_1\"}",
            MediaType.APPLICATION_JSON));

    List<Command> commands = gateway.listCommands("PN_1");

    assertThat(commands).containsExactly(
        new Command("menu", "lista de menu diario"),
        new Command("encuesta", "Encuesta de Ana"));
    server.verify();
  }

  @Test
  void listReturnsEmptyWhenNothingIsConfigured() {
    server.expect(requestTo(
            "https://graph.facebook.test/v21.0/PN_1?fields=conversational_automation"))
        .andRespond(withSuccess("{\"id\":\"PN_1\"}", MediaType.APPLICATION_JSON));

    assertThat(gateway.listCommands("PN_1")).isEmpty();
  }

  @Test
  void replacePostsTheFullCommandList() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/PN_1/conversational_automation"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{\"commands\":["
            + "{\"command_name\":\"menu\",\"command_description\":\"lista de menu diario\"},"
            + "{\"command_name\":\"encuesta2\",\"command_description\":\"Encuesta producto\"}"
            + "]}"))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

    gateway.replaceCommands("PN_1", List.of(
        new Command("menu", "lista de menu diario"),
        new Command("encuesta2", "Encuesta producto")));

    server.verify();
  }

  @Test
  void surfacesMetaErrorMessages() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/PN_1/conversational_automation"))
        .andRespond(withStatus(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\":{\"message\":\"Invalid command name\"}}"));

    assertThatThrownBy(() -> gateway.replaceCommands("PN_1", List.of(new Command("x y", "d"))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Invalid command name");
  }
}
