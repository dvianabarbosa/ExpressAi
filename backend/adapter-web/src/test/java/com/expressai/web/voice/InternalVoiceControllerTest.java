package com.expressai.web.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.BuildVoiceSessionContextUseCase;
import com.expressai.application.port.in.BuildVoiceSessionContextUseCase.CatalogItem;
import com.expressai.application.port.in.BuildVoiceSessionContextUseCase.VoiceSessionContext;
import com.expressai.application.port.in.GetVoiceOrderStatusUseCase;
import com.expressai.application.port.in.GetVoiceOrderStatusUseCase.VoiceOrderStatus;
import com.expressai.application.port.in.PlaceVoiceOrderUseCase;
import com.expressai.application.port.in.PlaceVoiceOrderUseCase.VoiceOrderPlaced;
import com.expressai.application.port.in.RecordVoiceCallUseCase;
import com.expressai.application.port.in.RequestHumanHandoffUseCase;
import com.expressai.application.port.in.ScheduleReminderUseCase;
import com.expressai.application.port.in.ScheduleReminderUseCase.Reason;
import com.expressai.application.port.in.ScheduleReminderUseCase.Rejected;
import com.expressai.application.port.in.ScheduleReminderUseCase.Scheduled;
import com.expressai.application.spend.AiKeyUnavailableException;
import com.expressai.application.spend.SpendCapReachedException;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.PaidBy;
import com.expressai.domain.enums.PaymentStatus;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.WebSecurityConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Verifies the voice session endpoint is gated on the internal platform token (see
 *  {@code WebSecurityConfig}) rather than a user session — the voice-call agent is not a user, so
 *  it never carries the {@code X-ExpressAi-User-Email} header the normal internal-auth path
 *  expects. */
@WebMvcTest(controllers = InternalVoiceController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class})
@TestPropertySource(properties = "expressai.backend.internal-token=test-internal-token")
class InternalVoiceControllerTest {

  @Autowired MockMvc mvc;

  @MockitoBean BuildVoiceSessionContextUseCase buildContext;
  @MockitoBean RecordVoiceCallUseCase recordCall;
  @MockitoBean RequestHumanHandoffUseCase handoff;
  @MockitoBean PlaceVoiceOrderUseCase placeOrder;
  @MockitoBean GetVoiceOrderStatusUseCase orderStatus;
  @MockitoBean ScheduleReminderUseCase scheduleReminder;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @Test
  void the_session_endpoint_is_refused_without_the_internal_token() throws Exception {
    mvc.perform(get("/api/internal/voice/session")
            .param("called", "34600000091").param("caller", "34600000092"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void the_session_endpoint_is_served_with_the_internal_token() throws Exception {
    when(buildContext.build(any())).thenReturn(new VoiceSessionContext(
        "bot-1", "conv-1", "instructions for the call", "greet the caller", "voice prompt",
        "backend prompt", "es", false, true,
        true, List.of(new CatalogItem("item-1", "Feijoada Leve", 1150L, "eur", 5))));

    mvc.perform(get("/api/internal/voice/session")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .param("called", "34600000091").param("caller", "34600000092"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.instructions").isNotEmpty())
        .andExpect(jsonPath("$.remindersEnabled").value(true))
        .andExpect(jsonPath("$.catalog[0].sellableId").value("item-1"))
        .andExpect(jsonPath("$.catalog[0].priceMinor").value(1150));
  }

  @Test
  void the_session_carries_the_openai_key_the_call_runs_on_and_who_pays_for_it() throws Exception {
    when(buildContext.build(any())).thenReturn(new VoiceSessionContext(
        "bot-1", "conv-1", "instructions", "greet", "voice prompt", "backend prompt", "es", false,
        true, true, List.of(), "sk-owner-key", PaidBy.OWNER));

    mvc.perform(get("/api/internal/voice/session")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .param("called", "34600000091").param("caller", "34600000092"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.openaiApiKey").value("sk-owner-key"))
        .andExpect(jsonPath("$.paidBy").value("OWNER"));
  }

  @Test
  void a_free_account_or_one_without_an_openai_key_is_refused_so_the_agent_says_its_fallback_line()
      throws Exception {
    when(buildContext.build(any()))
        .thenThrow(new SpendCapReachedException("bot-1", AiProvider.OPENAI));

    mvc.perform(get("/api/internal/voice/session")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .param("called", "34600000091").param("caller", "34600000092"))
        .andExpect(status().isPaymentRequired())
        .andExpect(jsonPath("$.error").value("spend_cap_reached"))
        .andExpect(content().string(org.hamcrest.Matchers.not(
            org.hamcrest.Matchers.containsString("sk-"))));
  }

  @Test
  void a_failing_openai_key_is_refused_too() throws Exception {
    when(buildContext.build(any())).thenThrow(new AiKeyUnavailableException(AiProvider.OPENAI));

    mvc.perform(get("/api/internal/voice/session")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .param("called", "34600000091").param("caller", "34600000092"))
        .andExpect(status().isPaymentRequired());
  }

  @Test
  void the_calls_endpoint_hands_the_sessions_paid_by_to_the_use_case() throws Exception {
    mvc.perform(post("/api/internal/voice/calls")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_CALL_BODY.replace("\"direction\"", "\"paidBy\": \"OWNER\", \"direction\"")))
        .andExpect(status().isCreated());

    org.mockito.ArgumentCaptor<RecordVoiceCallUseCase.Command> captor =
        org.mockito.ArgumentCaptor.forClass(RecordVoiceCallUseCase.Command.class);
    verify(recordCall).record(captor.capture());
    assertThat(captor.getValue().paidBy()).isEqualTo(PaidBy.OWNER);
  }

  private static final String VALID_CALL_BODY = """
      {
        "conversationId": "conv-1",
        "externalCallId": "SCL_abc123",
        "direction": "INBOUND",
        "outcome": "COMPLETED",
        "startedAt": "2026-08-06T09:00:00Z",
        "endedAt": "2026-08-06T09:01:30Z",
        "durationSeconds": 90,
        "transcript": "cliente: hola",
        "summary": "Preguntó por la carta"
      }
      """;

  @Test
  void the_calls_endpoint_is_refused_without_the_internal_token() throws Exception {
    // POST (unlike the /session GET) is also subject to CSRF, and CSRF is only waived for
    // requests that already carry the correct internal token (see
    // WebSecurityConfig#filterChain's ignoringRequestMatchers). Without the token this is refused
    // by the CSRF filter itself — 403, not 401 — before ever reaching the internal-token check.
    // Either way the use case must never run.
    mvc.perform(post("/api/internal/voice/calls")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_CALL_BODY))
        .andExpect(status().isForbidden());
    verify(recordCall, never()).record(any());
  }

  @Test
  void the_calls_endpoint_is_served_with_the_internal_token() throws Exception {
    mvc.perform(post("/api/internal/voice/calls")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_CALL_BODY))
        .andExpect(status().isCreated());
    verify(recordCall).record(any());
  }

  @Test
  void a_blank_conversation_id_is_rejected_at_the_boundary_before_reaching_the_use_case() throws Exception {
    // Input from the voice service is untrusted: a missing/blank field must fail validation here
    // rather than flow into a domain constructor as a bogus id.
    mvc.perform(post("/api/internal/voice/calls")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "conversationId": "",
                  "externalCallId": "SCL_abc123",
                  "direction": "INBOUND",
                  "outcome": "COMPLETED",
                  "startedAt": "2026-08-06T09:00:00Z",
                  "endedAt": "2026-08-06T09:01:30Z",
                  "durationSeconds": 90
                }
                """))
        .andExpect(status().isBadRequest());
    verify(recordCall, never()).record(any());
  }

  @Test
  void the_calls_endpoint_accepts_called_and_caller_in_place_of_a_conversationId() throws Exception {
    // F1: when the agent's earlier /session call failed, it never received a conversationId —
    // (called, caller) is the fallback shape that still lets the call be recorded.
    mvc.perform(post("/api/internal/voice/calls")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "called": "34600000091",
                  "caller": "34600000092",
                  "externalCallId": "SCL_no-session",
                  "direction": "INBOUND",
                  "outcome": "FAILED",
                  "startedAt": "2026-08-06T09:00:00Z",
                  "endedAt": "2026-08-06T09:00:05Z",
                  "durationSeconds": 0
                }
                """))
        .andExpect(status().isCreated());

    org.mockito.ArgumentCaptor<RecordVoiceCallUseCase.Command> captor =
        org.mockito.ArgumentCaptor.forClass(RecordVoiceCallUseCase.Command.class);
    verify(recordCall).record(captor.capture());
    RecordVoiceCallUseCase.Command command = captor.getValue();
    org.assertj.core.api.Assertions.assertThat(command.conversationId()).isNull();
    org.assertj.core.api.Assertions.assertThat(command.calledNumberE164()).isEqualTo("34600000091");
    org.assertj.core.api.Assertions.assertThat(command.callerE164()).isEqualTo("34600000092");
  }

  @Test
  void the_calls_endpoint_rejects_neither_a_conversationId_nor_called_and_caller() throws Exception {
    mvc.perform(post("/api/internal/voice/calls")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "externalCallId": "SCL_neither",
                  "direction": "INBOUND",
                  "outcome": "FAILED",
                  "startedAt": "2026-08-06T09:00:00Z",
                  "endedAt": "2026-08-06T09:00:05Z",
                  "durationSeconds": 0
                }
                """))
        .andExpect(status().isBadRequest());
    verify(recordCall, never()).record(any());
  }

  @Test
  void the_calls_endpoint_rejects_both_a_conversationId_and_called_and_caller_as_ambiguous()
      throws Exception {
    mvc.perform(post("/api/internal/voice/calls")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "conversationId": "conv-1",
                  "called": "34600000091",
                  "caller": "34600000092",
                  "externalCallId": "SCL_both",
                  "direction": "INBOUND",
                  "outcome": "COMPLETED",
                  "startedAt": "2026-08-06T09:00:00Z",
                  "endedAt": "2026-08-06T09:00:05Z",
                  "durationSeconds": 0
                }
                """))
        .andExpect(status().isBadRequest());
    verify(recordCall, never()).record(any());
  }

  @Test
  void a_blank_external_call_id_is_rejected_at_the_boundary_before_reaching_the_use_case() throws Exception {
    // F2: externalCallId is the retry-dedupe key; a blank one must never reach the use case, or
    // every no-answer/blank retry would collide on the same empty key.
    mvc.perform(post("/api/internal/voice/calls")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "conversationId": "conv-1",
                  "externalCallId": "",
                  "direction": "INBOUND",
                  "outcome": "COMPLETED",
                  "startedAt": "2026-08-06T09:00:00Z",
                  "endedAt": "2026-08-06T09:01:30Z",
                  "durationSeconds": 90
                }
                """))
        .andExpect(status().isBadRequest());
    verify(recordCall, never()).record(any());
  }

  private static final String VALID_HANDOFF_BODY = """
      {
        "conversationId": "conv-1",
        "reason": "El cliente quiere hablar con una persona"
      }
      """;

  @Test
  void the_handoff_endpoint_is_refused_without_the_internal_token() throws Exception {
    // Same CSRF-before-auth ordering as /calls: POST without the token is refused by the CSRF
    // filter (403), before the internal-token check even runs.
    mvc.perform(post("/api/internal/voice/handoff")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_HANDOFF_BODY))
        .andExpect(status().isForbidden());
    verify(handoff, never()).request(any());
  }

  @Test
  void the_handoff_endpoint_is_served_with_the_internal_token() throws Exception {
    mvc.perform(post("/api/internal/voice/handoff")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_HANDOFF_BODY))
        .andExpect(status().isOk());
    verify(handoff).request(new RequestHumanHandoffUseCase.Command(
        "conv-1", "El cliente quiere hablar con una persona", "VOICE"));
  }

  @Test
  void a_blank_handoff_reason_is_rejected_at_the_boundary_before_reaching_the_use_case()
      throws Exception {
    // The voice agent is untrusted input, same lesson as the /calls endpoint: a blank reason
    // would defeat the whole point of the trace the owner is meant to read.
    mvc.perform(post("/api/internal/voice/handoff")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "conversationId": "conv-1",
                  "reason": ""
                }
                """))
        .andExpect(status().isBadRequest());
    verify(handoff, never()).request(any());
  }

  private static final String VALID_CHECKOUT_BODY = """
      {"conversationId":"conv-1",
       "lines":[{"sellableId":"item-1","quantity":2}],
       "fulfilment":{"mode":"PICKUP"},
       "clientOrderId":"order-attempt-1"}""";

  @Test
  void the_checkout_endpoint_is_served_with_the_internal_token() throws Exception {
    when(placeOrder.place(any())).thenReturn(
        new VoiceOrderPlaced("pay-1", 2, 2400L, "EUR", true));

    mvc.perform(post("/api/internal/voice/checkout")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_CHECKOUT_BODY))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.paymentId").value("pay-1"))
        .andExpect(jsonPath("$.itemCount").value(2))
        .andExpect(jsonPath("$.sentToWhatsapp").value(true));
  }

  @Test
  void the_checkout_response_body_never_contains_a_payment_url() throws Exception {
    when(placeOrder.place(any())).thenReturn(
        new VoiceOrderPlaced("pay-1", 2, 2400L, "EUR", true));

    String body = mvc.perform(post("/api/internal/voice/checkout")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_CHECKOUT_BODY))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();

    assertThat(body).doesNotContain("http");
    assertThat(body).doesNotContain("checkout.stripe.com");
  }

  @Test
  void the_checkout_endpoint_is_refused_without_the_internal_token() throws Exception {
    mvc.perform(post("/api/internal/voice/checkout")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isForbidden());
    verify(placeOrder, never()).place(any());
  }

  @Test
  void a_checkout_request_with_no_lines_is_rejected_at_the_boundary() throws Exception {
    mvc.perform(post("/api/internal/voice/checkout")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"conversationId":"conv-1","lines":[],"fulfilment":{"mode":"PICKUP"},
                 "clientOrderId":"order-attempt-1"}"""))
        .andExpect(status().isBadRequest());
    verify(placeOrder, never()).place(any());
  }

  @Test
  void a_checkout_request_without_a_clientOrderId_is_rejected_at_the_boundary() throws Exception {
    // F1: clientOrderId is the retry-dedupe key; a blank one must never reach the use case, or
    // every retry would collide on the same empty key.
    mvc.perform(post("/api/internal/voice/checkout")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"conversationId":"conv-1",
                 "lines":[{"sellableId":"item-1","quantity":2}],
                 "fulfilment":{"mode":"PICKUP"}}"""))
        .andExpect(status().isBadRequest());
    verify(placeOrder, never()).place(any());
  }

  @Test
  void the_order_status_endpoint_is_refused_without_the_internal_token() throws Exception {
    mvc.perform(get("/api/internal/voice/orders/pay-1"))
        .andExpect(status().isUnauthorized());
    verify(orderStatus, never()).status(any());
  }

  @Test
  void the_order_status_endpoint_reports_paid_for_a_completed_payment() throws Exception {
    when(orderStatus.status("pay-1"))
        .thenReturn(new VoiceOrderStatus("pay-1", PaymentStatus.COMPLETED, true));

    mvc.perform(get("/api/internal/voice/orders/pay-1")
            .header("X-ExpressAi-Internal-Token", "test-internal-token"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.paymentId").value("pay-1"))
        .andExpect(jsonPath("$.status").value("COMPLETED"))
        .andExpect(jsonPath("$.paid").value(true));
  }

  @Test
  void the_order_status_endpoint_reports_not_paid_for_a_refunded_payment() throws Exception {
    // The single most important behaviour of this endpoint: REFUNDED is terminal but must never
    // read as paid, or the agent would confirm an order out loud that had just been refunded.
    when(orderStatus.status("pay-1"))
        .thenReturn(new VoiceOrderStatus("pay-1", PaymentStatus.REFUNDED, false));

    mvc.perform(get("/api/internal/voice/orders/pay-1")
            .header("X-ExpressAi-Internal-Token", "test-internal-token"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REFUNDED"))
        .andExpect(jsonPath("$.paid").value(false));
  }

  @Test
  void the_order_status_endpoint_rejects_an_unknown_payment_id() throws Exception {
    when(orderStatus.status("nope")).thenThrow(new IllegalArgumentException("unknown payment nope"));

    mvc.perform(get("/api/internal/voice/orders/nope")
            .header("X-ExpressAi-Internal-Token", "test-internal-token"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void the_order_status_response_body_never_contains_a_payment_url() throws Exception {
    when(orderStatus.status("pay-1"))
        .thenReturn(new VoiceOrderStatus("pay-1", PaymentStatus.COMPLETED, true));

    String body = mvc.perform(get("/api/internal/voice/orders/pay-1")
            .header("X-ExpressAi-Internal-Token", "test-internal-token"))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();

    assertThat(body).doesNotContain("http");
    assertThat(body).doesNotContain("checkout.stripe.com");
  }

  // --- /reminders: the voice-agent counterpart of the set_oneshot_reminder chat tool -------------
  // Closes the gap a real call exposed: the agent promised "I'll remind you when you
  // reopen" with no backend capability behind it.

  private static final String VALID_REMINDER_BODY = """
      {
        "conversationId": "conv-1",
        "fireAtIso": "2026-09-01T09:00",
        "instruction": "El negocio ha reabierto"
      }
      """;

  @Test
  void the_reminders_endpoint_is_refused_without_the_internal_token() throws Exception {
    mvc.perform(post("/api/internal/voice/reminders")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_REMINDER_BODY))
        .andExpect(status().isForbidden());
    verify(scheduleReminder, never()).schedule(any());
  }

  @Test
  void the_reminders_endpoint_schedules_and_returns_a_spoken_safe_date_and_time() throws Exception {
    when(scheduleReminder.schedule(any())).thenReturn(
        new Scheduled("reminder-1", java.time.Instant.parse("2026-09-01T07:00:00Z"),
            java.time.ZoneId.of("Europe/Madrid")));

    mvc.perform(post("/api/internal/voice/reminders")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_REMINDER_BODY))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.date").value("2026-09-01"))
        .andExpect(jsonPath("$.time").value("09:00"));
  }

  @Test
  void the_reminders_response_never_carries_an_internal_reminder_id_or_a_url() throws Exception {
    when(scheduleReminder.schedule(any())).thenReturn(
        new Scheduled("reminder-1", java.time.Instant.parse("2026-09-01T07:00:00Z"),
            java.time.ZoneId.of("Europe/Madrid")));

    String body = mvc.perform(post("/api/internal/voice/reminders")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_REMINDER_BODY))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();

    assertThat(body).doesNotContain("reminder-1");
    assertThat(body).doesNotContain("http");
  }

  @Test
  void a_blank_conversation_id_is_rejected_at_the_boundary_for_reminders() throws Exception {
    mvc.perform(post("/api/internal/voice/reminders")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"conversationId":"","fireAtIso":"2026-09-01T09:00","instruction":"Avisar"}"""))
        .andExpect(status().isBadRequest());
    verify(scheduleReminder, never()).schedule(any());
  }

  @Test
  void a_blank_fire_at_iso_is_rejected_at_the_boundary() throws Exception {
    mvc.perform(post("/api/internal/voice/reminders")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"conversationId":"conv-1","fireAtIso":"","instruction":"Avisar"}"""))
        .andExpect(status().isBadRequest());
    verify(scheduleReminder, never()).schedule(any());
  }

  @Test
  void a_blank_instruction_is_rejected_at_the_boundary() throws Exception {
    mvc.perform(post("/api/internal/voice/reminders")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"conversationId":"conv-1","fireAtIso":"2026-09-01T09:00","instruction":""}"""))
        .andExpect(status().isBadRequest());
    verify(scheduleReminder, never()).schedule(any());
  }

  @Test
  void a_rejected_outcome_maps_to_a_client_error_instead_of_a_fabricated_success() throws Exception {
    // The tool description tells the model about the future-only/30-day rules so it self-checks
    // before calling — but the backend is the actual enforcement, so a violation that reaches here
    // (a miscalculating model) must be a real refusal, never a 200 with made-up content.
    when(scheduleReminder.schedule(any())).thenReturn(new Rejected(Reason.TOO_FAR_OUT, null));

    mvc.perform(post("/api/internal/voice/reminders")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_REMINDER_BODY))
        .andExpect(status().isBadRequest());
  }

  @Test
  void remindersDisabledIsRefusedAsAConflictNotASilentSuccess() throws Exception {
    // Defensive: /session already withholds the tool when remindersEnabled is false, so this
    // should not normally be reachable — but the endpoint must not silently invent a success if it
    // is (a stale session, a misbehaving client).
    when(scheduleReminder.schedule(any())).thenReturn(new Rejected(Reason.REMINDERS_DISABLED, null));

    mvc.perform(post("/api/internal/voice/reminders")
            .header("X-ExpressAi-Internal-Token", "test-internal-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_REMINDER_BODY))
        .andExpect(status().isConflict());
  }
}
