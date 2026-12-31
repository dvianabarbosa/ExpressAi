package com.expressai.external.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.Component;
import com.expressai.application.port.out.WhatsappTemplateGateway.CreateTemplateCommand;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateCategory;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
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

class WabaTemplateGatewayTest {

  private static final String API_VERSION = "v21.0";

  private RestTemplate template;
  private MockRestServiceServer server;
  private WhatsappTemplateGateway gateway;

  @BeforeEach
  void setUp() {
    template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://graph.facebook.test")
        .defaultHeader("Authorization", "Bearer waba-test-token")
        .requestFactory(template.getRequestFactory())
        .build();
    gateway = new WabaTemplateGateway(
        client, API_VERSION, "APP_1", "waba-test-token", new ObjectMapper());
  }

  @Test
  void createTemplatePostsComponentsAndReturnsSummary() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/message_templates"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{"
            + "\"name\":\"daily_menu_reminder\","
            + "\"language\":\"es_ES\","
            + "\"category\":\"MARKETING\","
            + "\"components\":["
            +   "{\"type\":\"HEADER\",\"format\":\"TEXT\",\"text\":\"Menú de hoy\"},"
            +   "{\"type\":\"BODY\",\"text\":\"Hola {{1}}, hoy: {{2}}\"},"
            +   "{\"type\":\"FOOTER\",\"text\":\"Responde STOP\"}"
            + "]}"))
        .andRespond(withSuccess(
            "{\"id\":\"1234567890\",\"status\":\"PENDING\",\"category\":\"MARKETING\"}",
            MediaType.APPLICATION_JSON));

    TemplateSummary summary = gateway.createTemplate(new CreateTemplateCommand(
        "WABA_1",
        "daily_menu_reminder",
        "es_ES",
        TemplateCategory.MARKETING,
        List.of(
            Component.textHeader("Menú de hoy"),
            Component.body("Hola {{1}}, hoy: {{2}}"),
            Component.footer("Responde STOP"))));

    assertThat(summary.id()).isEqualTo("1234567890");
    assertThat(summary.name()).isEqualTo("daily_menu_reminder");
    assertThat(summary.status()).isEqualTo("PENDING");
    assertThat(summary.language()).isEqualTo("es_ES");
    server.verify();
  }

  @Test
  void createTemplateEmitsBodyExampleForVariables() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/message_templates"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{"
            + "\"components\":["
            +   "{\"type\":\"BODY\",\"text\":\"Hola {{1}}, hoy {{2}}\","
            +    "\"example\":{\"body_text\":[[\"María\",\"paella\"]]}}"
            + "]}"))
        .andRespond(withSuccess(
            "{\"id\":\"9\",\"status\":\"PENDING\",\"category\":\"UTILITY\"}",
            MediaType.APPLICATION_JSON));

    gateway.createTemplate(new CreateTemplateCommand(
        "WABA_1", "with_var", "es_ES", TemplateCategory.UTILITY,
        List.of(Component.body("Hola {{1}}, hoy {{2}}", List.of("María", "paella")))));

    server.verify();
  }

  @Test void readsLaterPagesBeforeDecidingATemplateIsAbsent() {
    server.expect(requestTo(containsString("/WABA_1/message_templates")))
        .andRespond(withSuccess("""
            {"data":[],"paging":{"next":"https://other.invalid","cursors":{"after":"next"}}}
            """, MediaType.APPLICATION_JSON));
    server.expect(requestTo(containsString("after=next")))
        .andRespond(withSuccess("""
            {"data":[{"name":"manager_welcome","language":"es","status":"APPROVED"}]}
            """, MediaType.APPLICATION_JSON));
    assertThat(gateway.listTemplates("WABA_1")).extracting(TemplateSummary::name)
        .containsExactly("manager_welcome");
    server.verify();
  }

  @Test
  void listTemplatesMapsDataArray() {
    server.expect(requestTo(containsString("/v21.0/WABA_1/message_templates")))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":["
                + "{\"id\":\"1\",\"name\":\"hello\",\"status\":\"APPROVED\","
                + "\"category\":\"UTILITY\",\"language\":\"en_US\"},"
                + "{\"id\":\"2\",\"name\":\"promo\",\"status\":\"PENDING\","
                + "\"category\":\"MARKETING\",\"language\":\"es_ES\"}"
                + "],\"paging\":{}}",
            MediaType.APPLICATION_JSON));

    List<TemplateSummary> templates = gateway.listTemplates("WABA_1");

    assertThat(templates).hasSize(2);
    assertThat(templates.get(0).name()).isEqualTo("hello");
    assertThat(templates.get(0).status()).isEqualTo("APPROVED");
    assertThat(templates.get(1).category()).isEqualTo("MARKETING");
    // No components in this response → no variables advertised.
    assertThat(templates.get(0).headerParamCount()).isZero();
    assertThat(templates.get(0).bodyParamCount()).isZero();
    server.verify();
  }

  @Test
  void listTemplatesParsesHeaderAndBodyParamCounts() {
    server.expect(requestTo(containsString("fields=name,status,category,language,id,components")))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":[{"
                + "\"id\":\"7\",\"name\":\"promo\",\"status\":\"APPROVED\","
                + "\"category\":\"MARKETING\",\"language\":\"es_ES\",\"components\":["
                + "  {\"type\":\"HEADER\",\"format\":\"TEXT\",\"text\":\"Hola {{1}}\"},"
                + "  {\"type\":\"BODY\",\"text\":\"Tu pedido {{1}} para {{2}}\"},"
                + "  {\"type\":\"FOOTER\",\"text\":\"Gracias\"}"
                + "]}]}",
            MediaType.APPLICATION_JSON));

    TemplateSummary promo = gateway.listTemplates("WABA_1").get(0);

    assertThat(promo.headerParamCount()).isEqualTo(1);
    assertThat(promo.bodyParamCount()).isEqualTo(2);
    assertThat(promo.bodyText()).isEqualTo("Tu pedido {{1}} para {{2}}");
    assertThat(promo.headerText()).isEqualTo("Hola {{1}}");
    server.verify();
  }

  @Test
  void listTemplatesParsesHeaderFooterAndBodyExamplesForPrefill() {
    server.expect(requestTo(containsString("/message_templates")))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":[{"
                + "\"id\":\"5\",\"name\":\"promo\",\"status\":\"APPROVED\","
                + "\"category\":\"MARKETING\",\"language\":\"es_ES\",\"components\":["
                + "  {\"type\":\"HEADER\",\"format\":\"TEXT\",\"text\":\"Menú\"},"
                + "  {\"type\":\"BODY\",\"text\":\"Hola {{1}}, hoy {{2}}\","
                + "   \"example\":{\"body_text\":[[\"María\",\"paella\"]]}},"
                + "  {\"type\":\"FOOTER\",\"text\":\"Gracias\"}"
                + "]}]}",
            MediaType.APPLICATION_JSON));

    TemplateSummary promo = gateway.listTemplates("WABA_1").get(0);

    assertThat(promo.headerText()).isEqualTo("Menú");
    assertThat(promo.footerText()).isEqualTo("Gracias");
    assertThat(promo.bodyExamples()).containsExactly("María", "paella");
    server.verify();
  }

  @Test
  void editTemplatePostsComponentsToTemplateId() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/tmpl-9"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{"
            + "\"category\":\"MARKETING\","
            + "\"components\":[{\"type\":\"BODY\",\"text\":\"Hola, gracias\"}]"
            + "}"))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

    gateway.editTemplate(new WhatsappTemplateGateway.EditTemplateCommand(
        "tmpl-9", TemplateCategory.MARKETING,
        List.of(Component.body("Hola, gracias")), List.of()));

    server.verify();
  }

  @Test
  void listTemplatesParsesQuickReplyButtonsAndFindsUnsubscribeIndex() {
    server.expect(requestTo(containsString("/message_templates")))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":[{"
                + "\"id\":\"9\",\"name\":\"promo\",\"status\":\"APPROVED\","
                + "\"category\":\"MARKETING\",\"language\":\"es_ES\",\"components\":["
                + "  {\"type\":\"BODY\",\"text\":\"Hola\"},"
                + "  {\"type\":\"BUTTONS\",\"buttons\":["
                + "    {\"type\":\"QUICK_REPLY\",\"text\":\"Ver menú\"},"
                + "    {\"type\":\"QUICK_REPLY\",\"text\":\"Cancelar suscripción\"}"
                + "  ]}"
                + "]}]}",
            MediaType.APPLICATION_JSON));

    TemplateSummary promo = gateway.listTemplates("WABA_1").get(0);

    assertThat(promo.quickReplyButtons()).containsExactly("Ver menú", "Cancelar suscripción");
    assertThat(promo.unsubscribeButtonIndex()).isEqualTo(1);
  }

  @Test
  void listTemplatesReportsNoUnsubscribeIndexWhenNoSuchButton() {
    server.expect(requestTo(containsString("/message_templates")))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":[{"
                + "\"id\":\"9\",\"name\":\"promo\",\"status\":\"APPROVED\","
                + "\"category\":\"MARKETING\",\"language\":\"es_ES\",\"components\":["
                + "  {\"type\":\"BODY\",\"text\":\"Hola\"},"
                + "  {\"type\":\"BUTTONS\",\"buttons\":["
                + "    {\"type\":\"QUICK_REPLY\",\"text\":\"Ver menú\"}"
                + "  ]}"
                + "]}]}",
            MediaType.APPLICATION_JSON));

    TemplateSummary promo = gateway.listTemplates("WABA_1").get(0);

    assertThat(promo.quickReplyButtons()).containsExactly("Ver menú");
    assertThat(promo.unsubscribeButtonIndex()).isEqualTo(-1);
  }

  @Test
  void listTemplatesRecognisesTheCopyCodeButtonOfAnAuthenticationTemplate() {
    server.expect(requestTo(containsString("/message_templates")))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":[{"
                + "\"id\":\"9\",\"name\":\"fl_login_code\",\"status\":\"APPROVED\","
                + "\"category\":\"AUTHENTICATION\",\"language\":\"es_ES\",\"components\":["
                + "  {\"type\":\"BODY\",\"text\":\"{{1}} es tu código de verificación.\"},"
                + "  {\"type\":\"BUTTONS\",\"buttons\":["
                + "    {\"type\":\"OTP\",\"otp_type\":\"COPY_CODE\",\"text\":\"Copiar código\"}"
                + "  ]}"
                + "]}]}",
            MediaType.APPLICATION_JSON));

    TemplateSummary login = gateway.listTemplates("WABA_1").get(0);

    assertThat(login.otpButton()).isTrue();
    assertThat(login.bodyParamCount()).isEqualTo(1);
    assertThat(login.quickReplyButtons()).isEmpty();
  }

  @Test
  void anAuthenticationBodyWithoutTextStillTakesTheCodeAsItsOnlyParameter() {
    server.expect(requestTo(containsString("/message_templates")))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":[{"
                + "\"id\":\"9\",\"name\":\"fl_login_code\",\"status\":\"APPROVED\","
                + "\"category\":\"AUTHENTICATION\",\"language\":\"es_ES\",\"components\":["
                + "  {\"type\":\"BODY\",\"add_security_recommendation\":true},"
                + "  {\"type\":\"BUTTONS\",\"buttons\":[{\"type\":\"OTP\",\"otp_type\":\"COPY_CODE\"}]}"
                + "]}]}",
            MediaType.APPLICATION_JSON));

    TemplateSummary login = gateway.listTemplates("WABA_1").get(0);

    assertThat(login.otpButton()).isTrue();
    assertThat(login.bodyParamCount()).isEqualTo(1);
  }

  @Test
  void aTemplateWithQuickRepliesOnlyIsNotACodeTemplate() {
    server.expect(requestTo(containsString("/message_templates")))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":[{"
                + "\"id\":\"9\",\"name\":\"promo\",\"status\":\"APPROVED\","
                + "\"category\":\"UTILITY\",\"language\":\"es_ES\",\"components\":["
                + "  {\"type\":\"BODY\",\"text\":\"Hola\"},"
                + "  {\"type\":\"BUTTONS\",\"buttons\":[{\"type\":\"QUICK_REPLY\",\"text\":\"Ver\"}]}"
                + "]}]}",
            MediaType.APPLICATION_JSON));

    TemplateSummary promo = gateway.listTemplates("WABA_1").get(0);

    assertThat(promo.otpButton()).isFalse();
    assertThat(promo.incompletePreview()).isFalse();
    assertThat(promo.bodyParamCount()).isZero();
  }

  @Test
  void listTemplatesRecognisesTheCopyCodeButtonAsMetaListsIt() {
    // Verbatim shape of an approved Authentication template as Graph returns it (fl_login_code_v2,
    // 2026-10-22): the OTP button created as type OTP comes back as a URL button.
    TemplateSummary login = listOneAuthenticationTemplateWithButton(
        "{\"type\":\"URL\",\"text\":\"Copiar código\","
            + "\"url\":\"https://www.whatsapp.com/otp/code/?otp_type=COPY_CODE"
            + "&code_expiration_minutes=10&code=otp{{1}}\"}");

    assertThat(login.otpButton()).isTrue();
    assertThat(login.bodyParamCount()).isEqualTo(1);
    assertThat(login.quickReplyButtons()).isEmpty();
  }

  @Test
  void anOrdinaryUrlButtonIsNotACodeButton() {
    TemplateSummary summary = listOneAuthenticationTemplateWithButton(
        "{\"type\":\"URL\",\"text\":\"Ver\",\"url\":\"https://example.com/track/{{1}}\"}");

    assertThat(summary.otpButton()).isFalse();
    assertThat(summary.incompletePreview()).isTrue();
  }

  @Test
  void aUrlButtonOnALookAlikeHostIsNotACodeButton() {
    TemplateSummary summary = listOneAuthenticationTemplateWithButton(
        "{\"type\":\"URL\",\"text\":\"Copiar\","
            + "\"url\":\"https://www.whatsapp.com.example.net/otp/code/?otp_type=COPY_CODE&code=otp{{1}}\"}");

    assertThat(summary.otpButton()).isFalse();
    assertThat(summary.incompletePreview()).isTrue();
  }

  @Test
  void aUrlButtonWithoutAUrlIsNotACodeButton() {
    TemplateSummary summary = listOneAuthenticationTemplateWithButton(
        "{\"type\":\"URL\",\"text\":\"Copiar código\"}");

    assertThat(summary.otpButton()).isFalse();
    assertThat(summary.incompletePreview()).isTrue();
  }

  private TemplateSummary listOneAuthenticationTemplateWithButton(String buttonJson) {
    server.expect(requestTo(containsString("/message_templates")))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":[{"
                + "\"id\":\"9\",\"name\":\"fl_login_code_v2\",\"status\":\"APPROVED\","
                + "\"category\":\"AUTHENTICATION\",\"language\":\"es_ES\",\"components\":["
                + "  {\"type\":\"BODY\",\"text\":\"Tu código de verificación es *{{1}}*.\"},"
                + "  {\"type\":\"BUTTONS\",\"buttons\":[" + buttonJson + "]}"
                + "]}]}",
            MediaType.APPLICATION_JSON));
    return gateway.listTemplates("WABA_1").get(0);
  }

  @Test
  void aTemplateWithoutButtonsIsNotACodeTemplate() {
    server.expect(requestTo(containsString("/message_templates")))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":[{"
                + "\"id\":\"9\",\"name\":\"plain\",\"status\":\"APPROVED\","
                + "\"category\":\"UTILITY\",\"language\":\"es_ES\",\"components\":["
                + "  {\"type\":\"BODY\",\"text\":\"Hola {{1}}.\"}"
                + "]}]}",
            MediaType.APPLICATION_JSON));

    assertThat(gateway.listTemplates("WABA_1").get(0).otpButton()).isFalse();
  }

  @Test
  void createTemplateSendsMetasFixedAuthenticationShape() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/message_templates"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{"
            + "\"name\":\"fl_login_code\",\"language\":\"es_ES\",\"category\":\"AUTHENTICATION\","
            + "\"components\":["
            +   "{\"type\":\"BODY\",\"add_security_recommendation\":true},"
            +   "{\"type\":\"FOOTER\",\"code_expiration_minutes\":10},"
            +   "{\"type\":\"BUTTONS\",\"buttons\":["
            +     "{\"type\":\"OTP\",\"otp_type\":\"COPY_CODE\",\"text\":\"Copiar código\"}]}"
            + "]}", true))
        .andRespond(withSuccess(
            "{\"id\":\"77\",\"status\":\"APPROVED\",\"category\":\"AUTHENTICATION\"}",
            MediaType.APPLICATION_JSON));

    TemplateSummary created = gateway.createTemplate(
        new com.expressai.application.port.out.WhatsappTemplateGateway.CreateTemplateCommand(
            "WABA_1", "fl_login_code", "es_ES",
            com.expressai.application.port.out.WhatsappTemplateGateway.TemplateCategory.AUTHENTICATION,
            java.util.List.of(), java.util.List.of(),
            new com.expressai.application.port.out.WhatsappTemplateGateway.Authentication(
                10, true, "Copiar código")));

    assertThat(created.id()).isEqualTo("77");
    server.verify();
  }

  @Test
  void createTemplateAuthenticationOmitsTheSecurityRecommendationWhenAskedTo() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/message_templates"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{\"components\":["
            + "{\"type\":\"BODY\",\"add_security_recommendation\":false},"
            + "{\"type\":\"FOOTER\",\"code_expiration_minutes\":5},"
            + "{\"type\":\"BUTTONS\",\"buttons\":[{\"type\":\"OTP\",\"otp_type\":\"COPY_CODE\","
            + "\"text\":\"Copy\"}]}]}"))
        .andRespond(withSuccess("{\"id\":\"78\"}", MediaType.APPLICATION_JSON));

    gateway.createTemplate(
        new com.expressai.application.port.out.WhatsappTemplateGateway.CreateTemplateCommand(
            "WABA_1", "fl_login_code", "en_US",
            com.expressai.application.port.out.WhatsappTemplateGateway.TemplateCategory.AUTHENTICATION,
            java.util.List.of(), java.util.List.of(),
            new com.expressai.application.port.out.WhatsappTemplateGateway.Authentication(5, false, "Copy")));

    server.verify();
  }

  @Test
  void createTemplateAuthenticationNeverSendsBodyTextWhichMetaRejects() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/message_templates"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(request -> assertThat(
            ((org.springframework.mock.http.client.MockClientHttpRequest) request).getBodyAsString())
            .doesNotContain("\"text\":\"Tu"))
        .andRespond(withSuccess("{\"id\":\"79\"}", MediaType.APPLICATION_JSON));

    gateway.createTemplate(
        new com.expressai.application.port.out.WhatsappTemplateGateway.CreateTemplateCommand(
            "WABA_1", "fl_login_code", "es_ES",
            com.expressai.application.port.out.WhatsappTemplateGateway.TemplateCategory.AUTHENTICATION,
            java.util.List.of(
                com.expressai.application.port.out.WhatsappTemplateGateway.Component.body("Tu {{1}}")),
            java.util.List.of(),
            new com.expressai.application.port.out.WhatsappTemplateGateway.Authentication(
                10, true, "Copiar código")));

    server.verify();
  }

  @Test
  void createTemplateEmitsImageHeaderWithHandleExample() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/message_templates"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{"
            + "\"components\":["
            +   "{\"type\":\"HEADER\",\"format\":\"IMAGE\","
            +    "\"example\":{\"header_handle\":[\"h:ABC123\"]}},"
            +   "{\"type\":\"BODY\",\"text\":\"Mira el menú de hoy\"}"
            + "]}"))
        .andRespond(withSuccess(
            "{\"id\":\"11\",\"status\":\"PENDING\",\"category\":\"MARKETING\"}",
            MediaType.APPLICATION_JSON));

    gateway.createTemplate(new CreateTemplateCommand(
        "WABA_1", "promo_img", "es_ES", TemplateCategory.MARKETING,
        List.of(Component.imageHeader("h:ABC123"), Component.body("Mira el menú de hoy"))));

    server.verify();
  }

  @Test
  void uploadHeaderImageOpensSessionThenUploadsBytesWithOAuthHeader() {
    // Real Meta session ids embed an HMAC as "?sig=..." — it must survive as a genuine query
    // string (an encoded "%3Fsig" reaches Meta as an empty sig → "HMAC check failed").
    server.expect(requestTo(
            "https://graph.facebook.test/v21.0/APP_1/uploads?file_length=3&file_type=image/jpeg"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess(
            "{\"id\":\"upload:SESSION_9?sig=ABC-123\"}", MediaType.APPLICATION_JSON));
    server.expect(requestTo("https://graph.facebook.test/v21.0/upload:SESSION_9?sig=ABC-123"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
            .header("Authorization", "OAuth waba-test-token"))
        .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
            .header("file_offset", "0"))
        .andRespond(withSuccess("{\"h\":\"h:HANDLE_42\"}", MediaType.APPLICATION_JSON));

    String handle = gateway.uploadHeaderImage(new byte[] {1, 2, 3}, "image/jpeg");

    assertThat(handle).isEqualTo("h:HANDLE_42");
    server.verify();
  }

  @Test
  void uploadHeaderImageFailsWhenAppIdMissing() {
    WhatsappTemplateGateway noApp = new WabaTemplateGateway(
        RestClient.builder()
            .baseUrl("https://graph.facebook.test")
            .requestFactory(template.getRequestFactory())
            .build(),
        API_VERSION, "", "tok", new ObjectMapper());

    assertThatThrownBy(() -> noApp.uploadHeaderImage(new byte[] {1}, "image/jpeg"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("META_APP_ID");
  }

  @Test
  void listTemplatesReportsImageHeaderFormat() {
    server.expect(requestTo(containsString("/message_templates")))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":[{"
                + "\"id\":\"8\",\"name\":\"lote\",\"status\":\"APPROVED\","
                + "\"category\":\"UTILITY\",\"language\":\"es\",\"components\":["
                + "  {\"type\":\"HEADER\",\"format\":\"IMAGE\"},"
                + "  {\"type\":\"BODY\",\"text\":\"Sin variables\"}"
                + "]}]}",
            MediaType.APPLICATION_JSON));

    TemplateSummary t = gateway.listTemplates("WABA_1").get(0);

    assertThat(t.headerFormat()).isEqualTo("IMAGE");
    assertThat(t.headerText()).isNull();
    server.verify();
  }

  @Test
  void listTemplatesReportsZeroParamsForMediaHeader() {
    server.expect(requestTo(containsString("/message_templates")))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"data\":[{"
                + "\"id\":\"8\",\"name\":\"lote\",\"status\":\"APPROVED\","
                + "\"category\":\"UTILITY\",\"language\":\"es\",\"components\":["
                + "  {\"type\":\"HEADER\",\"format\":\"IMAGE\"},"
                + "  {\"type\":\"BODY\",\"text\":\"Sin variables\"}"
                + "]}]}",
            MediaType.APPLICATION_JSON));

    TemplateSummary t = gateway.listTemplates("WABA_1").get(0);

    assertThat(t.headerParamCount()).isZero();
    assertThat(t.bodyParamCount()).isZero();
    server.verify();
  }

  @Test
  void deleteTemplateIssuesDeleteByName() {
    server.expect(requestTo(containsString("/v21.0/WABA_1/message_templates")))
        .andExpect(method(HttpMethod.DELETE))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

    gateway.deleteTemplate("WABA_1", "old_template");

    server.verify();
  }

  @Test
  void createTemplateSurfacesGraphErrorMessage() {
    server.expect(requestTo("https://graph.facebook.test/v21.0/WABA_1/message_templates"))
        .andRespond(withStatus(HttpStatus.BAD_REQUEST)
            .body("{\"error\":{\"message\":\"Template name already exists\",\"code\":100}}")
            .contentType(MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> gateway.createTemplate(new CreateTemplateCommand(
        "WABA_1", "dup", "en_US", TemplateCategory.UTILITY, List.of(Component.body("hi")))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("already exists");
  }
}
