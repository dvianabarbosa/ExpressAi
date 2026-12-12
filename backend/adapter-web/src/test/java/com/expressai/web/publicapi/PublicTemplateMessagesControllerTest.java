package com.expressai.web.publicapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.SendApiTemplateMessageUseCase;
import com.expressai.application.port.in.SendApiTemplateMessageUseCase.Command;
import com.expressai.application.port.in.SendApiTemplateMessageUseCase.QuickReply;
import com.expressai.application.port.in.SendApiTemplateMessageUseCase.Result;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.exception.TemplateMessageException;
import com.expressai.domain.exception.TemplateMessageException.Code;
import com.expressai.domain.id.ApiKeyId;
import com.expressai.domain.id.BotId;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.ApiKeyAuthentication;
import com.expressai.web.security.WebSecurityConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = PublicTemplateMessagesController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, TemplateMessagesExceptionHandler.class})
class PublicTemplateMessagesControllerTest {

  private static final BotId BOT = BotId.of("bot-1");
  private static final String BODY = """
      {"to": "+34611222333",
       "template": "fl_visit_request",
       "language": "es",
       "body_params": ["María", "82.5", "Benihome · 3 hab · 85.5 m²", "mar 20/10 10:00", "K7QD2M"],
       "quick_replies": [{"title": "Aceptar",  "payload": "accept:K7QD2M"},
                         {"title": "Rechazar", "payload": "decline:K7QD2M"}]}""";

  @Autowired MockMvc mvc;

  @MockitoBean SendApiTemplateMessageUseCase sendTemplate;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @Test
  void createsAndReturnsTheContractBody() throws Exception {
    when(sendTemplate.send(eq(BOT), any())).thenReturn(new Result("wamid.OUT1", "sent"));

    mvc.perform(request(BODY, "7f1c-uuid"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value("wamid.OUT1"))
        .andExpect(jsonPath("$.status").value("sent"));

    ArgumentCaptor<Command> captor = ArgumentCaptor.forClass(Command.class);
    verify(sendTemplate).send(eq(BOT), captor.capture());
    Command command = captor.getValue();
    assertThat(command.idempotencyKey()).isEqualTo("7f1c-uuid");
    assertThat(command.to()).isEqualTo("+34611222333");
    assertThat(command.template()).isEqualTo("fl_visit_request");
    assertThat(command.language()).isEqualTo("es");
    assertThat(command.bodyParams()).containsExactly(
        "María", "82.5", "Benihome · 3 hab · 85.5 m²", "mar 20/10 10:00", "K7QD2M");
    assertThat(command.quickReplies()).containsExactly(
        new QuickReply("Aceptar", "accept:K7QD2M"), new QuickReply("Rechazar", "decline:K7QD2M"));
  }

  @Test
  void quickRepliesAreOptional() throws Exception {
    when(sendTemplate.send(eq(BOT), any())).thenReturn(new Result("w", "sent"));
    mvc.perform(request("{\"to\":\"+34611222333\",\"template\":\"t\",\"language\":\"es\","
            + "\"body_params\":[\"a\"]}", "k"))
        .andExpect(status().isCreated());

    ArgumentCaptor<Command> captor = ArgumentCaptor.forClass(Command.class);
    verify(sendTemplate).send(eq(BOT), captor.capture());
    assertThat(captor.getValue().quickReplies()).isEmpty();
  }

  @Test
  void buttonParamsReachTheService() throws Exception {
    when(sendTemplate.send(eq(BOT), any())).thenReturn(new Result("w", "sent"));
    mvc.perform(request("{\"to\":\"+34611222333\",\"template\":\"fl_login_code\","
            + "\"language\":\"es_ES\",\"body_params\":[\"483920\"],"
            + "\"button_params\":[\"483920\"]}", "k"))
        .andExpect(status().isCreated());

    ArgumentCaptor<Command> captor = ArgumentCaptor.forClass(Command.class);
    verify(sendTemplate).send(eq(BOT), captor.capture());
    assertThat(captor.getValue().buttonParams()).containsExactly("483920");
  }

  @Test
  void buttonParamsAreOptional() throws Exception {
    when(sendTemplate.send(eq(BOT), any())).thenReturn(new Result("w", "sent"));
    mvc.perform(request(BODY, "k")).andExpect(status().isCreated());

    ArgumentCaptor<Command> captor = ArgumentCaptor.forClass(Command.class);
    verify(sendTemplate).send(eq(BOT), captor.capture());
    assertThat(captor.getValue().buttonParams()).isEmpty();
  }

  @Test
  void aWrongTypedButtonParamsFieldIsAnInvalidParamsBody() throws Exception {
    mvc.perform(request("{\"to\":\"+34611222333\",\"button_params\":\"nope\"}", "k"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("invalid_params"));
  }

  @Test
  void unknownFieldsAreIgnored() throws Exception {
    when(sendTemplate.send(eq(BOT), any())).thenReturn(new Result("w", "sent"));
    mvc.perform(request("{\"to\":\"+34611222333\",\"template\":\"t\",\"language\":\"es\","
            + "\"body_params\":[],\"future\":true}", "k"))
        .andExpect(status().isCreated());
  }

  @Test
  void aMissingIdempotencyHeaderReachesTheServiceAsNullAndIsRejectedThere() throws Exception {
    when(sendTemplate.send(eq(BOT), any())).thenThrow(
        new TemplateMessageException(Code.INVALID_PARAMS, "Idempotency-Key header is required"));
    mvc.perform(request(BODY, null))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("invalid_params"));
  }

  @ParameterizedTest
  @EnumSource(Code.class)
  void everyServiceErrorMapsToItsStatusAndCodeBody(Code code) throws Exception {
    when(sendTemplate.send(eq(BOT), any()))
        .thenThrow(new TemplateMessageException(code, "boom for " + code));

    mvc.perform(request(BODY, "k"))
        .andExpect(status().is(code.status()))
        .andExpect(jsonPath("$.code").value(code.wire()))
        .andExpect(jsonPath("$.message").value("boom for " + code));
  }

  @Test
  void theStatusMeaningsMatchTheContract() {
    assertThat(Code.INVALID_RECIPIENT.status()).isIn(400, 422);
    assertThat(Code.TEMPLATE_NOT_FOUND.status()).isEqualTo(422);
    assertThat(Code.INVALID_PARAMS.status()).isEqualTo(422);
    assertThat(Code.IDEMPOTENCY_KEY_REUSE.status()).isEqualTo(422);
    assertThat(Code.RATE_LIMITED.status()).isEqualTo(429);
    assertThat(Code.UNAVAILABLE.status()).isEqualTo(503);
    assertThat(Code.INVALID_RECIPIENT.wire()).isEqualTo("invalid_recipient");
    assertThat(Code.TEMPLATE_NOT_FOUND.wire()).isEqualTo("template_not_found");
    assertThat(Code.INVALID_PARAMS.wire()).isEqualTo("invalid_params");
  }

  @Test
  void aBotWithoutIntegrationsIsForbidden() throws Exception {
    when(sendTemplate.send(eq(BOT), any()))
        .thenThrow(new CapabilityNotProvisionedException(BOT, "INTEGRATIONS"));
    mvc.perform(request(BODY, "k")).andExpect(status().isForbidden());
  }

  @Test
  void aMissingKeyIsUnauthorizedAndNothingIsSent() throws Exception {
    mvc.perform(post("/api/v1/template-messages").contentType(MediaType.APPLICATION_JSON)
            .header("Idempotency-Key", "k").content(BODY))
        .andExpect(status().isUnauthorized());
    verify(sendTemplate, never()).send(any(), any());
  }

  @Test
  void malformedJsonIsAnInvalidParamsBodyNotAStackTrace() throws Exception {
    mvc.perform(request("{not json", "k"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("invalid_params"));
    verify(sendTemplate, never()).send(any(), any());
  }

  @Test
  void anEmptyBodyIsAnInvalidParamsBody() throws Exception {
    mvc.perform(request("", "k"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("invalid_params"));
  }

  @Test
  void aWrongTypedFieldIsAnInvalidParamsBody() throws Exception {
    mvc.perform(request("{\"to\":\"+34611222333\",\"body_params\":\"nope\"}", "k"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("invalid_params"));
  }

  @Test
  void aNullEntryInQuickRepliesReachesTheServiceForValidation() throws Exception {
    when(sendTemplate.send(eq(BOT), any())).thenThrow(
        new TemplateMessageException(Code.INVALID_PARAMS, "every quick reply needs a 'title'"));
    mvc.perform(request("{\"to\":\"+34611222333\",\"template\":\"t\",\"language\":\"es\","
            + "\"quick_replies\":[null]}", "k"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("invalid_params"));
  }

  private MockHttpServletRequestBuilder request(String body, String idempotencyKey) {
    MockHttpServletRequestBuilder builder = post("/api/v1/template-messages")
        .with(authentication(new ApiKeyAuthentication(BOT, ApiKeyId.of("key-1"))))
        .contentType(MediaType.APPLICATION_JSON)
        .content(body);
    return idempotencyKey == null ? builder : builder.header("Idempotency-Key", idempotencyKey);
  }
}
