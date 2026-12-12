package com.expressai.external.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.WhatsappFlowGateway.PublishSurveyFlowCommand;
import com.expressai.application.port.out.WhatsappFlowGateway.PublishedFlow;
import com.expressai.domain.valuetype.SurveyQuestion;
import com.fasterxml.jackson.databind.JsonNode;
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

class WabaFlowGatewayTest {

  private static final String API_VERSION = "v21.0";

  private MockRestServiceServer server;
  private WabaFlowGateway gateway;
  private final ObjectMapper mapper = new ObjectMapper();

  @BeforeEach
  void setUp() {
    RestTemplate template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://graph.facebook.test")
        .defaultHeader("Authorization", "Bearer waba-test-token")
        .requestFactory(template.getRequestFactory())
        .build();
    gateway = new WabaFlowGateway(client, API_VERSION, mapper);
  }

  private static PublishSurveyFlowCommand surveyCommand() {
    return new PublishSurveyFlowCommand(
        "WABA_1",
        "expressai_survey_abc_1",
        "Encuesta",
        "Enviar",
        "es",
        List.of(
            new SurveyQuestion("¿Cómo valoras el servicio?", SurveyQuestion.Type.SINGLE_CHOICE,
                true, List.of("Muy bueno", "Normal", "Malo")),
            new SurveyQuestion("¿Qué mejorarías?", SurveyQuestion.Type.TEXT, false, null),
            new SurveyQuestion("¿Qué días pides?", SurveyQuestion.Type.MULTI_CHOICE, false,
                List.of("Lunes", "Viernes"))));
  }

  @Test
  void publishesSurveyFlowOnTheWabaInOneCall() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/flows"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess("{\"id\":\"FLOW_42\"}", MediaType.APPLICATION_JSON));

    PublishedFlow published = gateway.publishSurveyFlow(surveyCommand());

    assertThat(published.id()).isEqualTo("FLOW_42");
    assertThat(published.screen()).isEqualTo("SURVEY");
    server.verify();
  }

  @Test
  void generatesOneScreenFlowJsonWithAllComponentTypes() throws Exception {
    JsonNode flow = mapper.readTree(gateway.surveyFlowJson(surveyCommand()));

    assertThat(flow.path("version").asText()).isEqualTo(WabaFlowGateway.FLOW_JSON_VERSION);
    JsonNode screen = flow.path("screens").get(0);
    assertThat(screen.path("id").asText()).isEqualTo("SURVEY");
    assertThat(screen.path("terminal").asBoolean()).isTrue();

    JsonNode form = screen.path("layout").path("children").get(0);
    assertThat(form.path("type").asText()).isEqualTo("Form");
    JsonNode children = form.path("children");
    // 3 questions × (subheading + input) + footer
    assertThat(children).hasSize(7);
    assertThat(children.get(0).path("type").asText()).isEqualTo("TextSubheading");
    assertThat(children.get(1).path("type").asText()).isEqualTo("RadioButtonsGroup");
    assertThat(children.get(1).path("name").asText()).isEqualTo("como_valoras_el_servicio");
    assertThat(children.get(1).path("data-source").get(0).path("id").asText()).isEqualTo("muy_bueno");
    assertThat(children.get(1).path("data-source").get(0).path("title").asText()).isEqualTo("Muy bueno");
    assertThat(children.get(3).path("type").asText()).isEqualTo("TextArea");
    assertThat(children.get(5).path("type").asText()).isEqualTo("CheckboxGroup");

    JsonNode footer = children.get(6);
    assertThat(footer.path("type").asText()).isEqualTo("Footer");
    assertThat(footer.path("label").asText()).isEqualTo("Enviar");
    JsonNode action = footer.path("on-click-action");
    assertThat(action.path("name").asText()).isEqualTo("complete");
    assertThat(action.path("payload").path("como_valoras_el_servicio").asText())
        .isEqualTo("${form.como_valoras_el_servicio}");
    assertThat(action.path("payload").path("que_mejorarias").asText())
        .isEqualTo("${form.que_mejorarias}");
  }

  @Test
  void surfacesMetaValidationMessageOnRejectedFlow() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/flows"))
        .andRespond(withStatus(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\":{\"message\":\"Invalid Flow JSON\",\"error_user_msg\":"
                + "\"El flujo contiene un componente no válido\"}}"));

    assertThatThrownBy(() -> gateway.publishSurveyFlow(surveyCommand()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("componente no válido");
  }

  @Test
  void deprecatesReplacedFlows() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/FLOW_1/deprecate"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

    gateway.deprecateFlow("FLOW_1");

    server.verify();
  }
}
