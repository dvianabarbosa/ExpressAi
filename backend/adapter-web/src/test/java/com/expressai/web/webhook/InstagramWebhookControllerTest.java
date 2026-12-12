package com.expressai.web.webhook;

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

import com.expressai.application.port.in.IngestIncomingInstagramMessageUseCase;
import com.expressai.application.port.in.IngestIncomingInstagramMessageUseCase.Command;
import com.expressai.application.port.in.IngestIncomingInstagramMessageUseCase.IngestResult;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.WebSecurityConfig;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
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

@WebMvcTest(controllers = InstagramWebhookController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class})
@TestPropertySource(properties = {
    "expressai.instagram.verify-token=ig-verify-token",
    "expressai.instagram.app-secret=ig-app-secret"
})
class InstagramWebhookControllerTest {

  @Autowired MockMvc mvc;

  @MockitoBean IngestIncomingInstagramMessageUseCase ingest;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  // ── GET /verify handshake ───────────────────────────────────────────────────

  @Test
  void verifyEchoesChallengeWhenVerifyTokenMatches() throws Exception {
    mvc.perform(get("/api/webhooks/instagram")
            .param("hub.mode", "subscribe")
            .param("hub.verify_token", "ig-verify-token")
            .param("hub.challenge", "challenge-123"))
        .andExpect(status().isOk())
        .andExpect(content().string("challenge-123"));
  }

  @Test
  void verifyReturns403WhenVerifyTokenDoesNotMatch() throws Exception {
    mvc.perform(get("/api/webhooks/instagram")
            .param("hub.mode", "subscribe")
            .param("hub.verify_token", "wrong-token")
            .param("hub.challenge", "challenge-123"))
        .andExpect(status().isForbidden());
  }

  // ── POST signature + dispatch ───────────────────────────────────────────────

  @Test
  void rejectsPostWithoutSignature() throws Exception {
    mvc.perform(post("/api/webhooks/instagram")
            .contentType(MediaType.APPLICATION_JSON)
            .content(textPayload("BOT_IG", "CUSTOMER_IG", "mid.1", "hola")))
        .andExpect(status().isUnauthorized());

    verify(ingest, never()).ingest(any());
  }

  @Test
  void rejectsPostWithBadSignature() throws Exception {
    mvc.perform(post("/api/webhooks/instagram")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha256=" + "00".repeat(32))
            .content(textPayload("BOT_IG", "CUSTOMER_IG", "mid.2", "hola")))
        .andExpect(status().isUnauthorized());

    verify(ingest, never()).ingest(any());
  }

  @Test
  void textMessageWithValidSignatureIsForwardedToIngest() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);
    String payload = textPayload("BOT_IG", "CUSTOMER_IG", "mid.3", "hola, ¿qué hay hoy?");

    mvc.perform(post("/api/webhooks/instagram")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha256=" + hmacHex("ig-app-secret", payload))
            .content(payload))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ok").value(true));

    ArgumentCaptor<Command> captor = ArgumentCaptor.forClass(Command.class);
    verify(ingest).ingest(captor.capture());
    Command cmd = captor.getValue();
    assertThat(cmd.recipientIgUserId()).isEqualTo("BOT_IG");
    assertThat(cmd.senderIgsid()).isEqualTo("CUSTOMER_IG");
    assertThat(cmd.messageId()).isEqualTo("mid.3");
    assertThat(cmd.text()).isEqualTo("hola, ¿qué hay hoy?");
  }

  @Test
  void echoMessagesAreSkipped() throws Exception {
    String payload = """
        {"object":"instagram","entry":[{"id":"BOT_IG","messaging":[
          {"sender":{"id":"BOT_IG"},"recipient":{"id":"CUSTOMER_IG"},
           "message":{"mid":"mid.echo","text":"our own reply","is_echo":true}}]}]}
        """;

    mvc.perform(post("/api/webhooks/instagram")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha256=" + hmacHex("ig-app-secret", payload))
            .content(payload))
        .andExpect(status().isOk());

    verify(ingest, never()).ingest(any());
  }

  @Test
  void nonInstagramObjectIsIgnored() throws Exception {
    String payload = """
        {"object":"whatsapp_business_account","entry":[{"id":"X","messaging":[
          {"sender":{"id":"A"},"recipient":{"id":"B"},"message":{"mid":"m","text":"t"}}]}]}
        """;

    mvc.perform(post("/api/webhooks/instagram")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha256=" + hmacHex("ig-app-secret", payload))
            .content(payload))
        .andExpect(status().isOk());

    verify(ingest, never()).ingest(any());
  }

  @Test
  void attachmentMessageForwardsNullText() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.RECORDED_ONLY);
    String payload = """
        {"object":"instagram","entry":[{"id":"BOT_IG","messaging":[
          {"sender":{"id":"CUSTOMER_IG"},"recipient":{"id":"BOT_IG"},
           "message":{"mid":"mid.att","attachments":[{"type":"image"}]}}]}]}
        """;

    mvc.perform(post("/api/webhooks/instagram")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha256=" + hmacHex("ig-app-secret", payload))
            .content(payload))
        .andExpect(status().isOk());

    ArgumentCaptor<Command> captor = ArgumentCaptor.forClass(Command.class);
    verify(ingest).ingest(captor.capture());
    assertThat(captor.getValue().text()).isNull();
  }

  @Test
  void ingestFailureStillReturns200SoMetaDoesNotRetryForever() throws Exception {
    when(ingest.ingest(any())).thenThrow(new IllegalStateException("boom"));
    String payload = textPayload("BOT_IG", "CUSTOMER_IG", "mid.err", "hola");

    mvc.perform(post("/api/webhooks/instagram")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha256=" + hmacHex("ig-app-secret", payload))
            .content(payload))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ok").value(true));
  }

  // ── Helpers ─────────────────────────────────────────────────────────────────

  private static String textPayload(String recipientId, String senderId, String mid, String text) {
    return """
        {"object":"instagram","entry":[{"id":"%s","time":1720000000,"messaging":[
          {"sender":{"id":"%s"},"recipient":{"id":"%s"},"timestamp":1720000000,
           "message":{"mid":"%s","text":"%s"}}]}]}
        """.formatted(recipientId, senderId, recipientId, mid, text);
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
}
