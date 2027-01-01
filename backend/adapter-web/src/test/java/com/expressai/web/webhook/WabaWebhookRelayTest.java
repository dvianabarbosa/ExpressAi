package com.expressai.web.webhook;

import com.expressai.application.port.in.ImportConversationHistoryUseCase;
import com.expressai.application.port.in.ManagerMessagesUseCase;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase;
import com.expressai.application.port.in.RelayInboundWhatsappMessageUseCase;
import com.expressai.application.port.in.RelayInboundWhatsappMessageUseCase.Command;
import com.expressai.application.port.in.UpdateMessageDeliveryStatusUseCase;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.WebSecurityConfig;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The adapter decides what becomes a {@code message.received} event: text and template
 *  quick-reply taps only (spec 2026-10-18 §4). */
@WebMvcTest(controllers = WabaWebhookController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class})
@TestPropertySource(properties = {
    "expressai.whatsapp.waba.verify-token=expected-verify-token",
    "expressai.whatsapp.waba.app-secret=app-secret-bytes"
})
class WabaWebhookRelayTest {

  @Autowired MockMvc mvc;
  @MockitoBean ManagerMessagesUseCase manager;

  @MockitoBean IngestIncomingWhatsappMessageUseCase ingest;
  @MockitoBean RelayInboundWhatsappMessageUseCase relay;
  @MockitoBean com.expressai.application.port.in.IngestOwnerEchoUseCase ingestOwnerEcho;
  @MockitoBean com.expressai.application.port.in.ImportConversationHistoryUseCase importHistory;
  @MockitoBean UpdateMessageDeliveryStatusUseCase updateDeliveryStatus;
  @MockitoBean com.expressai.application.port.in.SyncPhoneContactsUseCase syncPhoneContacts;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @Test
  void aTypedMessageIsRelayedAndStillIngested() throws Exception {
    send(message("wamid.T", "34611222333", "text", "\"text\":{\"body\":\"Sí\"}", "1792483262", null));

    Command command = captured();
    assertThat(command.phoneNumberId()).isEqualTo("PNID_1");
    assertThat(command.messageId()).isEqualTo("wamid.T");
    assertThat(command.from()).isEqualTo("34611222333");
    assertThat(command.text()).isEqualTo("Sí");
    assertThat(command.buttonPayload()).isNull();
    assertThat(command.contextMessageId()).isNull();
    assertThat(command.receivedAt()).isEqualTo(Instant.ofEpochSecond(1792483262L));
    verify(ingest).ingest(any());
  }

  @Test
  void aQuickReplyTapCarriesThePayloadTitleAndQuotedMessage() throws Exception {
    send(message("wamid.B", "34611222333", "button",
        "\"button\":{\"payload\":\"accept:K7QD2M\",\"text\":\"Aceptar\"}", "1792483262",
        "\"context\":{\"id\":\"wamid.OUT1\",\"from\":\"34999\"}"));

    Command command = captured();
    assertThat(command.buttonPayload()).isEqualTo("accept:K7QD2M");
    assertThat(command.text()).isEqualTo("Aceptar");
    assertThat(command.contextMessageId()).isEqualTo("wamid.OUT1");
    verify(ingest).ingest(any());
  }

  @Test
  void aMissingTimestampLeavesReceivedAtForTheServiceToFill() throws Exception {
    send(message("wamid.N", "34611222333", "text", "\"text\":{\"body\":\"hola\"}", null, null));
    assertThat(captured().receivedAt()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "image|\"image\":{\"id\":\"m1\",\"mime_type\":\"image/jpeg\"}",
      "audio|\"audio\":{\"id\":\"m2\",\"mime_type\":\"audio/ogg\"}",
      "document|\"document\":{\"id\":\"m3\",\"mime_type\":\"application/pdf\"}",
      "location|\"location\":{\"latitude\":39.9,\"longitude\":-0.07}",
      "interactive|\"interactive\":{\"type\":\"list_reply\",\"list_reply\":{\"id\":\"r1\",\"title\":\"x\"}}",
      "interactive|\"interactive\":{\"type\":\"button_reply\",\"button_reply\":{\"id\":\"b1\",\"title\":\"x\"}}",
      "order|\"order\":{\"catalog_id\":\"c\",\"product_items\":[]}",
      "reaction|\"reaction\":{\"emoji\":\"👍\",\"message_id\":\"wamid.OUT1\"}",
      "sticker|\"sticker\":{\"id\":\"s1\"}",
      "unsupported|\"errors\":[{\"code\":131051}]"
  })
  void otherMessageTypesDoNotEmitTheEvent(String spec) throws Exception {
    String type = spec.substring(0, spec.indexOf('|'));
    String body = spec.substring(spec.indexOf('|') + 1);
    send(message("wamid.O", "34611222333", type, body, "1792483262", null));
    verify(relay, never()).relay(any());
  }

  @Test
  void aTextTypeWithoutATextBodyDoesNotEmit() throws Exception {
    send(message("wamid.E", "34611222333", "text", "\"x\":1", "1792483262", null));
    verify(relay, never()).relay(any());
  }

  @Test
  void aButtonTypeWithoutAButtonBodyDoesNotEmit() throws Exception {
    send(message("wamid.E2", "34611222333", "button", "\"x\":1", "1792483262", null));
    verify(relay, never()).relay(any());
  }

  @Test
  void aBadSignatureEmitsNothing() throws Exception {
    String payload = wrap(message("wamid.S", "34611222333", "text", "\"text\":{\"body\":\"Sí\"}", null, null));
    mvc.perform(post("/api/webhooks/whatsapp").contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha256=" + "00".repeat(32)).content(payload))
        .andExpect(status().isUnauthorized());
    verify(relay, never()).relay(any());
  }

  @Test
  void aMissingSignatureEmitsNothing() throws Exception {
    mvc.perform(post("/api/webhooks/whatsapp").contentType(MediaType.APPLICATION_JSON)
            .content(wrap(message("wamid.S2", "34611222333", "text", "\"text\":{\"body\":\"Sí\"}", null, null))))
        .andExpect(status().isUnauthorized());
    verify(relay, never()).relay(any());
  }

  @Test
  void aStatusUpdateEmitsNothing() throws Exception {
    String payload = "{\"object\":\"whatsapp_business_account\",\"entry\":[{\"changes\":[{\"field\":\"messages\","
        + "\"value\":{\"metadata\":{\"phone_number_id\":\"PNID_1\"},\"statuses\":[{\"id\":\"wamid.OUT1\","
        + "\"status\":\"delivered\",\"timestamp\":\"1792483262\",\"recipient_id\":\"34611222333\"}]}}]}]}";
    sendRaw(payload);
    verify(relay, never()).relay(any());
  }

  @Test
  void aFailingRelayNeverBlocksTheNormalPipelineOrTheAck() throws Exception {
    doThrow(new IllegalStateException("boom")).when(relay).relay(any());
    send(message("wamid.X", "34611222333", "text", "\"text\":{\"body\":\"Sí\"}", null, null));
    verify(ingest).ingest(any());
  }

  // ---- helpers ------------------------------------------------------------------------

  private Command captured() {
    ArgumentCaptor<Command> captor = ArgumentCaptor.forClass(Command.class);
    verify(relay).relay(captor.capture());
    return captor.getValue();
  }

  private void send(String message) throws Exception {
    sendRaw(wrap(message));
  }

  private void sendRaw(String payload) throws Exception {
    mvc.perform(post("/api/webhooks/whatsapp").contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha256=" + hmacHex("app-secret-bytes", payload))
            .content(payload))
        .andExpect(status().isOk());
  }

  private static String message(
      String id, String from, String type, String body, String timestamp, String context) {
    return "{\"id\":\"" + id + "\",\"from\":\"" + from + "\",\"type\":\"" + type + "\","
        + (timestamp == null ? "" : "\"timestamp\":\"" + timestamp + "\",")
        + (context == null ? "" : context + ",") + body + "}";
  }

  private static String wrap(String message) {
    return "{\"object\":\"whatsapp_business_account\",\"entry\":[{\"changes\":[{\"field\":\"messages\","
        + "\"value\":{\"metadata\":{\"phone_number_id\":\"PNID_1\"},\"messages\":[" + message + "]}}]}]}";
  }

  private static String hmacHex(String secret, String body) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  @Test void sharedNumberPassesOnOnlyWhatTheManagerLeaves() throws Exception {
    org.mockito.Mockito.when(manager.matches("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.shared("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.privateEvent("PNID_1", "34555", "b", null)).thenReturn(true);
    org.mockito.Mockito.when(manager.privateEvent("PNID_1", "34555", "e", null)).thenReturn(true);
    org.mockito.Mockito.when(manager.receive(org.mockito.Mockito.eq("PNID_1"), any())).thenAnswer(
        i -> "34555".equals(i.<ManagerMessagesUseCase.Incoming>getArgument(1).phone()));
    send(message("a", "34555", "text", "\"text\":{\"body\":\"private\"}", null, null));
    send(message("b", "34555", "reaction", "\"reaction\":{\"message_id\":\"a\"}", null, null));
    org.mockito.Mockito.verifyNoInteractions(ingest, relay);
    send(message("c", "34666", "text", "\"text\":{\"body\":\"hello\"}", null, null));
    assertThat(captured().messageId()).isEqualTo("c");
    verify(ingest).ingest(any());
    String echo = "{\"id\":\"e\",\"from\":\"34999\",\"to\":\"%s\",\"type\":\"text\",\"text\":{\"body\":\"x\"}}";
    for (String to : java.util.List.of("34555", "34666")) {
      sendRaw(wrap(echo.formatted(to)).replace("\"field\":\"messages\"", "\"field\":\"smb_message_echoes\"")
          .replace("\"messages\":", "\"message_echoes\":"));
    }
    var sent = ArgumentCaptor.forClass(
        com.expressai.application.port.in.IngestOwnerEchoUseCase.Command.class);
    verify(ingestOwnerEcho).ingest(sent.capture());
    assertThat(sent.getValue().recipientWaId()).isEqualTo("34666");
  }

  @Test void invitationPayloadStaysOnTheManagerPathWhenShared() throws Exception {
    org.mockito.Mockito.when(manager.matches("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.shared("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.receive(org.mockito.Mockito.eq("PNID_1"), any())).thenReturn(true);
    send(message("tap", "34555", "button",
        "\"button\":{\"text\":\"Sí, empezar\",\"payload\":\"MANAGER_JOIN:secret\"}", null, null));
    verify(manager).receive("PNID_1", new ManagerMessagesUseCase.Incoming("tap", "34555", null,
        null, "MANAGER_JOIN:secret", null));
    org.mockito.Mockito.verifyNoInteractions(ingest, relay);
  }

  @Test void managerBypassesCustomerRelayAndCoexistence() throws Exception {
    org.mockito.Mockito.when(manager.matches("PNID_1")).thenReturn(true);
    String row = message("msg", "34555", "interactive",
        "\"interactive\":{\"list_reply\":{\"id\":\"MANAGER_BOT:a\"}}", null, null);
    send(row);
    send(row.replace("\"interactive\":", "\"group_id\":\"g\",\"interactive\":"));
    send(message("text", "34555", "text", "\"text\":{\"body\":\"hello\"}", null, null));
    send(message("like", "34555", "reaction",
        "\"reaction\":{\"message_id\":\"text\",\"emoji\":\"+\"}", null, null));
    for (String field : java.util.List.of("history", "smb_app_state_sync", "smb_message_echoes")) {
      sendRaw(wrap(row).replace("\"field\":\"messages\"", "\"field\":\"" + field + "\""));
    }
    verify(manager).receive("PNID_1", new ManagerMessagesUseCase.Incoming("msg", "34555", null, null,
        "MANAGER_BOT:a", null));
    verify(manager).receive("PNID_1", new ManagerMessagesUseCase.Incoming("text", "34555", "hello", null,
        null, null));
    verify(manager, org.mockito.Mockito.times(2)).receive(org.mockito.Mockito.eq("PNID_1"), any());
    org.mockito.Mockito.verifyNoInteractions(ingest, relay, ingestOwnerEcho, importHistory,
        syncPhoneContacts);
  }

  @Test void ownerFileGoesToTheManagerBeforeCustomerDispatch() throws Exception {
    org.mockito.Mockito.when(manager.matches("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.shared("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.receive(org.mockito.Mockito.eq("PNID_1"), any())).thenReturn(true);
    send(message("upload", "34555", "image",
        "\"image\":{\"id\":\"media\",\"mime_type\":\"image/jpeg\",\"caption\":\"save\"}", "1792483262", null));
    var incoming = ArgumentCaptor.forClass(ManagerMessagesUseCase.Incoming.class);
    verify(manager).receive(org.mockito.Mockito.eq("PNID_1"), incoming.capture());
    assertThat(incoming.getValue().media().mediaId()).isEqualTo("media");
    assertThat(incoming.getValue().media().caption()).isEqualTo("save");
    assertThat(incoming.getValue().text()).isNull();
    org.mockito.Mockito.verifyNoInteractions(ingest, relay, ingestOwnerEcho);
  }

  @Test void groupsAndSelfNeverLeaveManagerNumber() throws Exception {
    org.mockito.Mockito.when(manager.matches("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.shared("PNID_1")).thenReturn(true);
    for (String flag : java.util.List.of("\"group_id\":\"g\"", "\"from_me\":true", "\"fromMe\":true")) {
      send(message("id", "34555", "text", "\"text\":{\"body\":\"private\"}", null, flag));
    }
    verify(manager, never()).receive(org.mockito.Mockito.eq("PNID_1"), any());
    org.mockito.Mockito.verifyNoInteractions(ingest, relay);
  }

  @Autowired WabaWebhookController controller;

  @Test void lookupFailureIsRetriedWithoutLosingSiblingOrStatus() throws Exception {
    org.mockito.Mockito.when(manager.matches("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.shared("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.privateEvent("PNID_1", "34555", "bad", null))
        .thenThrow(new IllegalStateException()).thenReturn(true);
    String batch = message("bad", "34555", "reaction", "\"reaction\":{}", null, null)
        + "," + message("good", "34666", "text", "\"text\":{\"body\":\"hello\"}", null, null);
    sendRaw(wrap(batch).replace("\"messages\":[",
        "\"statuses\":[{\"id\":\"out\",\"status\":\"read\"}],\"messages\":["));
    verify(updateDeliveryStatus).update(any());
    verify(ingest).ingest(any());
    assertThat(captured().messageId()).isEqualTo("good");
    controller.retryRouting();
    verify(manager, org.mockito.Mockito.times(2)).privateEvent("PNID_1", "34555", "bad", null);
  }

  @Test void aMessageThatAlwaysFailsIsNotRetriedForEver() throws Exception {
    org.mockito.Mockito.when(manager.matches("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.receive(org.mockito.Mockito.eq("PNID_1"), any())).thenThrow(new IllegalStateException());
    send(message("bad", "34555", "text", "\"text\":{\"body\":\"hello\"}", null, null));
    for (int i = 0; i < 20; i++) controller.retryRouting();
    var attempts = ArgumentCaptor.forClass(ManagerMessagesUseCase.Incoming.class);
    verify(manager, org.mockito.Mockito.times(6)).receive(org.mockito.Mockito.eq("PNID_1"), attempts.capture());
    assertThat(attempts.getAllValues()).extracting(ManagerMessagesUseCase.Incoming::retry)
        .containsExactly(false, true, true, true, true, true);
    org.mockito.Mockito.verifyNoInteractions(ingest, relay);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void managerFailureStatusIsIndependentOfSharing(boolean shared) throws Exception {
    org.mockito.Mockito.when(manager.matches("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.shared("PNID_1")).thenReturn(shared);
    sendRaw(wrap("").replace("\"messages\":[]",
        "\"statuses\":[{\"id\":\"reply\",\"status\":\"failed\",\"errors\":[{\"code\":131042,\"title\":\"No payment\"}]}]"));
    verify(manager).deliveryFailed("PNID_1", "reply", "131042: No payment");
    verify(updateDeliveryStatus).update(new UpdateMessageDeliveryStatusUseCase.Command("reply",
        com.expressai.domain.enums.MessageDeliveryStatus.FAILED, "131042: No payment"));
    org.mockito.Mockito.verifyNoInteractions(ingest, relay);
  }

  @Test void signedHistoryChecksEachEventTimeAndEchoOnEveryReplay() throws Exception {
    org.mockito.Mockito.when(manager.matches("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.shared("PNID_1")).thenReturn(true);
    var at = Instant.ofEpochSecond(1792483262L);
    org.mockito.Mockito.when(manager.privateEvent("PNID_1", "34555", "hidden", at)).thenReturn(true);
    org.mockito.Mockito.when(manager.privateEvent("PNID_1", "34555", "echo", at)).thenReturn(true);
    org.mockito.Mockito.when(importHistory.importHistory(any()))
        .thenReturn(new ImportConversationHistoryUseCase.Result(1, 0));
    String history = """
        {"entry":[{"changes":[{"field":"history","value":{"metadata":{"phone_number_id":"PNID_1"},
          "history":[{"threads":[{"id":"34555","messages":[
            {"id":"hidden","from":"34555","timestamp":"1792483262","text":{"body":"private"}},
            {"id":"visitor","from":"34555","timestamp":"1792483263","text":{"body":"customer"}}
          ]}]}]}}]}]}
        """;
    String echo = """
        {"entry":[{"changes":[{"field":"smb_message_echoes","value":{
          "metadata":{"phone_number_id":"PNID_1"},"message_echoes":[
          {"id":"echo","to":"34555","timestamp":"1792483262","text":{"body":"private"}}]}}]}]}
        """;
    for (int i = 0; i < 2; i++) {
      sendRaw(history);
      sendRaw(echo);
    }
    verify(ingestOwnerEcho, never()).ingest(any());
    var commands = ArgumentCaptor.forClass(ImportConversationHistoryUseCase.Command.class);
    verify(importHistory, org.mockito.Mockito.times(2)).importHistory(commands.capture());
    assertThat(commands.getAllValues()).allSatisfy(command -> assertThat(command.messages())
        .extracting(ImportConversationHistoryUseCase.HistoryMessage::wamid)
        .containsExactly("visitor"));
  }

  @Test void signedInboundKeepsProviderTime() throws Exception {
    org.mockito.Mockito.when(manager.matches("PNID_1")).thenReturn(true);
    send(message("late", "34555", "text", "\"text\":{\"body\":\"hello\"}", "1792483262", null));
    verify(manager).receive("PNID_1", new ManagerMessagesUseCase.Incoming("late", "34555", "hello",
        null, null, null, Instant.ofEpochSecond(1792483262L)));
  }

  @Test void ordinaryNumberDropsBothDirectionsBeforeDispatch() throws Exception {
    org.mockito.Mockito.when(manager.privateEvent(org.mockito.Mockito.eq("PNID_1"),
        org.mockito.Mockito.eq("34999"), any(), any())).thenReturn(true);
    send(message("m", "34999", "text", "\"text\":{\"body\":\"private\"}", null, null));
    sendRaw("""
        {"entry":[{"changes":[
          {"field":"smb_message_echoes","value":{"metadata":{"phone_number_id":"PNID_1"},
            "message_echoes":[{"id":"e","to":"34999","text":{"body":"private"}}]}},
          {"field":"history","value":{"metadata":{"phone_number_id":"PNID_1"},
            "history":[{"threads":[{"id":"34999","messages":[
              {"id":"h","from":"34999","text":{"body":"private"}}]}]}]}}
        ]}]}
        """);
    org.mockito.Mockito.verifyNoInteractions(ingest, relay, ingestOwnerEcho, importHistory);
  }

  @Test void sharingAssistantKeepsSelfChatControls() throws Exception {
    org.mockito.Mockito.when(manager.matches("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.shared("PNID_1")).thenReturn(true);
    org.mockito.Mockito.when(manager.selfChat("PNID_1", "34999")).thenReturn(true);
    org.mockito.Mockito.when(manager.privateEvent("PNID_1", "34999", "self", null)).thenReturn(true);
    sendRaw("""
        {"entry":[{"changes":[{"field":"smb_message_echoes","value":{
          "metadata":{"phone_number_id":"PNID_1"},"message_echoes":[
          {"id":"self","to":"34999","text":{"body":"/bot"}}]}}]}]}
        """);
    verify(ingestOwnerEcho).ingest(org.mockito.Mockito.argThat(c -> c.selfChat()
        && "/bot".equals(c.content())));
    org.mockito.Mockito.verifyNoInteractions(ingest, relay, importHistory);
  }
}
