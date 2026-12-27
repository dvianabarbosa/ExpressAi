package com.expressai.web.webhook;

import com.expressai.application.port.in.ManagerMessagesUseCase;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.IngestCommand;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.IngestResult;
import com.expressai.application.port.in.UpdateMessageDeliveryStatusUseCase;
import com.expressai.application.port.in.UpdateMessageDeliveryStatusUseCase.Command;
import com.expressai.domain.enums.MessageDeliveryStatus;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.WebSecurityConfig;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = WabaWebhookController.class)
@ExtendWith(OutputCaptureExtension.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class})
@TestPropertySource(properties = {
    "expressai.whatsapp.waba.verify-token=expected-verify-token",
    "expressai.whatsapp.waba.app-secret=app-secret-bytes"
})
class WabaWebhookControllerTest {

  @Autowired MockMvc mvc;
  @MockitoBean ManagerMessagesUseCase manager;

  @MockitoBean IngestIncomingWhatsappMessageUseCase ingest;
  @MockitoBean com.expressai.application.port.in.IngestOwnerEchoUseCase ingestOwnerEcho;
  @MockitoBean com.expressai.application.port.in.ImportConversationHistoryUseCase importHistory;
  @MockitoBean UpdateMessageDeliveryStatusUseCase updateDeliveryStatus;
  @MockitoBean com.expressai.application.port.in.SyncPhoneContactsUseCase syncPhoneContacts;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  // ── GET /verify handshake ───────────────────────────────────────────────────

  @Test
  void verifyEchoesChallengeWhenVerifyTokenMatches() throws Exception {
    mvc.perform(get("/api/webhooks/whatsapp")
            .param("hub.mode", "subscribe")
            .param("hub.verify_token", "expected-verify-token")
            .param("hub.challenge", "challenge-123"))
        .andExpect(status().isOk())
        .andExpect(content().string("challenge-123"));
  }

  @Test
  void verifyReturns403WhenVerifyTokenDoesNotMatch() throws Exception {
    mvc.perform(get("/api/webhooks/whatsapp")
            .param("hub.mode", "subscribe")
            .param("hub.verify_token", "wrong-token")
            .param("hub.challenge", "challenge-123"))
        .andExpect(status().isForbidden());
  }

  @Test
  void verifyReturns403WhenModeIsNotSubscribe() throws Exception {
    mvc.perform(get("/api/webhooks/whatsapp")
            .param("hub.mode", "unsubscribe")
            .param("hub.verify_token", "expected-verify-token"))
        .andExpect(status().isForbidden());
  }

  // ── POST /event signature + dispatch ────────────────────────────────────────

  @Test
  void rejectsPostWithoutSignature() throws Exception {
    String payload = textPayload("PNID_1", "wamid.A", "5511999999999", "hi");

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .content(payload))
        .andExpect(status().isUnauthorized());

    verify(ingest, never()).ingest(any());
  }

  @Test
  void rejectsPostWithBadSignature() throws Exception {
    String payload = textPayload("PNID_1", "wamid.B", "5511999999999", "hi");

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha256=" + "00".repeat(32))
            .content(payload))
        .andExpect(status().isUnauthorized());

    verify(ingest, never()).ingest(any());
  }

  @Test
  void rejectsPostWithMalformedSignatureHeader() throws Exception {
    String payload = textPayload("PNID_1", "wamid.C", "5511999999999", "hi");

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha1=deadbeef")
            .content(payload))
        .andExpect(status().isUnauthorized());

    verify(ingest, never()).ingest(any());
  }

  @Test
  void textMessageWithValidSignatureIsForwardedToIngest() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);

    String payload = textPayload("PNID_1", "wamid.D", "5511999999999", "hello there");
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ok").value(true));

    ArgumentCaptor<IngestCommand> captor = ArgumentCaptor.forClass(IngestCommand.class);
    verify(ingest).ingest(captor.capture());
    IngestCommand cmd = captor.getValue();
    org.assertj.core.api.Assertions.assertThat(cmd.phoneNumberId()).isEqualTo("PNID_1");
    org.assertj.core.api.Assertions.assertThat(cmd.messageId()).isEqualTo("wamid.D");
    org.assertj.core.api.Assertions.assertThat(cmd.text()).isEqualTo("hello there");
    org.assertj.core.api.Assertions.assertThat(cmd.fromMe()).isFalse();
    org.assertj.core.api.Assertions.assertThat(cmd.audio()).isNull();
    org.assertj.core.api.Assertions.assertThat(cmd.remoteJid().value())
        .isEqualTo("5511999999999@s.whatsapp.net");
  }

  @Test
  void audioMessageForwardsMediaIdAndMimetype() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);

    String payload = "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"PNID_2\"},"
        + "      \"messages\":[{"
        + "        \"id\":\"wamid.E\","
        + "        \"from\":\"5511999999999\","
        + "        \"type\":\"audio\","
        + "        \"audio\":{\"id\":\"MEDIA_42\",\"mime_type\":\"audio/ogg; codecs=opus\"}"
        + "      }]"
        + "    }"
        + "  }]"
        + "}]}";
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    ArgumentCaptor<IngestCommand> captor = ArgumentCaptor.forClass(IngestCommand.class);
    verify(ingest).ingest(captor.capture());
    IngestCommand cmd = captor.getValue();
    org.assertj.core.api.Assertions.assertThat(cmd.audio()).isNotNull();
    org.assertj.core.api.Assertions.assertThat(cmd.audio().mediaId()).isEqualTo("MEDIA_42");
    org.assertj.core.api.Assertions.assertThat(cmd.audio().mimetype()).isEqualTo("audio/ogg; codecs=opus");
  }

  @Test
  void locationMessageForwardsCoordinates() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);

    String payload = "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"PNID_LOC\"},"
        + "      \"messages\":[{"
        + "        \"id\":\"wamid.LOC\","
        + "        \"from\":\"34600111222\","
        + "        \"type\":\"location\","
        + "        \"location\":{\"latitude\":39.9881891,\"longitude\":-0.033407}"
        + "      }]"
        + "    }"
        + "  }]"
        + "}]}";
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    ArgumentCaptor<IngestCommand> captor = ArgumentCaptor.forClass(IngestCommand.class);
    verify(ingest).ingest(captor.capture());
    IngestCommand cmd = captor.getValue();
    org.assertj.core.api.Assertions.assertThat(cmd.text()).isNull();
    org.assertj.core.api.Assertions.assertThat(cmd.location()).isNotNull();
    org.assertj.core.api.Assertions.assertThat(cmd.location().latitude()).isEqualTo(39.9881891);
    org.assertj.core.api.Assertions.assertThat(cmd.location().longitude()).isEqualTo(-0.033407);
  }

  @Test
  void unreadableTypeIsForwardedAsUnsupportedSoTheBotCanReply() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);

    // A live-location share: Meta delivers it as type 'unsupported' with no readable body.
    String payload = "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"PNID_UNS\"},"
        + "      \"messages\":[{"
        + "        \"id\":\"wamid.UNS\","
        + "        \"from\":\"34600111222\","
        + "        \"type\":\"unsupported\""
        + "      }]"
        + "    }"
        + "  }]"
        + "}]}";
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    ArgumentCaptor<IngestCommand> captor = ArgumentCaptor.forClass(IngestCommand.class);
    verify(ingest).ingest(captor.capture());
    org.assertj.core.api.Assertions.assertThat(captor.getValue().unsupportedType())
        .isEqualTo("unsupported");
  }

  @Test
  void reactionsAreDroppedWithoutIngest() throws Exception {
    String payload = "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"PNID_REACT\"},"
        + "      \"messages\":[{"
        + "        \"id\":\"wamid.REACT\","
        + "        \"from\":\"34600111222\","
        + "        \"type\":\"reaction\""
        + "      }]"
        + "    }"
        + "  }]"
        + "}]}";
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    verify(ingest, org.mockito.Mockito.never()).ingest(any());
  }

  @Test
  void imageMessageForwardsMediaPayloadWithCaption() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);

    String payload = "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"PNID_IMG\"},"
        + "      \"messages\":[{"
        + "        \"id\":\"wamid.IMG\","
        + "        \"from\":\"5511999999999\","
        + "        \"type\":\"image\","
        + "        \"image\":{\"id\":\"MEDIA_IMG_1\",\"mime_type\":\"image/jpeg\","
        + "\"sha256\":\"abc\",\"caption\":\"mi jardín\"}"
        + "      }]"
        + "    }"
        + "  }]"
        + "}]}";
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    ArgumentCaptor<IngestCommand> captor = ArgumentCaptor.forClass(IngestCommand.class);
    verify(ingest).ingest(captor.capture());
    IngestCommand cmd = captor.getValue();
    org.assertj.core.api.Assertions.assertThat(cmd.text()).isNull();
    org.assertj.core.api.Assertions.assertThat(cmd.media()).isNotNull();
    org.assertj.core.api.Assertions.assertThat(cmd.media().kind())
        .isEqualTo(IngestIncomingWhatsappMessageUseCase.MediaKind.IMAGE);
    org.assertj.core.api.Assertions.assertThat(cmd.media().mediaId()).isEqualTo("MEDIA_IMG_1");
    org.assertj.core.api.Assertions.assertThat(cmd.media().mimetype()).isEqualTo("image/jpeg");
    org.assertj.core.api.Assertions.assertThat(cmd.media().caption()).isEqualTo("mi jardín");
  }

  @Test
  void documentMessageForwardsMediaPayloadWithFilename() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);

    String payload = "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"PNID_DOC\"},"
        + "      \"messages\":[{"
        + "        \"id\":\"wamid.DOC\","
        + "        \"from\":\"5511999999999\","
        + "        \"type\":\"document\","
        + "        \"document\":{\"id\":\"MEDIA_DOC_1\",\"mime_type\":\"application/pdf\","
        + "\"filename\":\"justificante bizum.pdf\"}"
        + "      }]"
        + "    }"
        + "  }]"
        + "}]}";
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    ArgumentCaptor<IngestCommand> captor = ArgumentCaptor.forClass(IngestCommand.class);
    verify(ingest).ingest(captor.capture());
    IngestCommand cmd = captor.getValue();
    org.assertj.core.api.Assertions.assertThat(cmd.media()).isNotNull();
    org.assertj.core.api.Assertions.assertThat(cmd.media().kind())
        .isEqualTo(IngestIncomingWhatsappMessageUseCase.MediaKind.DOCUMENT);
    org.assertj.core.api.Assertions.assertThat(cmd.media().mediaId()).isEqualTo("MEDIA_DOC_1");
    org.assertj.core.api.Assertions.assertThat(cmd.media().filename())
        .isEqualTo("justificante bizum.pdf");
    org.assertj.core.api.Assertions.assertThat(cmd.media().caption()).isEmpty();
  }

  @Test
  void interactiveReplyButtonForwardsIdAndTitle() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);
    String payload = """
        {"object":"whatsapp_business_account","entry":[{"changes":[{"field":"messages","value":{
          "messaging_product":"whatsapp","metadata":{"phone_number_id":"PNID_6"},
          "messages":[{"context":{"from":"34611111111","id":"wamid.original"},
            "id":"wamid.tap","from":"5511999999999","type":"interactive",
            "interactive":{"type":"button_reply","button_reply":{
              "id":"OWNER_DECLINE:p1","title":"Rechazar"}}}]
        }}]}]}
        """;
    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha256=" + hmacHex("app-secret-bytes", payload))
            .content(payload))
        .andExpect(status().isOk());

    ArgumentCaptor<IngestCommand> captor = ArgumentCaptor.forClass(IngestCommand.class);
    verify(ingest).ingest(captor.capture());
    org.assertj.core.api.Assertions.assertThat(captor.getValue().buttonReply().payload())
        .isEqualTo("OWNER_DECLINE:p1");
    org.assertj.core.api.Assertions.assertThat(captor.getValue().buttonReply().text())
        .isEqualTo("Rechazar");
  }

  @Test
  void interactiveProductSelectionForwardsCatalogSelection() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);

    String payload = "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"PNID_6\"},"
        + "      \"messages\":[{"
        + "        \"id\":\"wamid.I\","
        + "        \"from\":\"5511999999999\","
        + "        \"type\":\"interactive\","
        + "        \"interactive\":{"
        + "          \"type\":\"product_list_reply\","
        + "          \"product_list_reply\":{"
        + "            \"id\":\"menu-lunes-lentejas-arroz\","
        + "            \"title\":\"Lentejas com Arroz\","
        + "            \"description\":\"Lentejas guisadas con chorizo, zanahoria y verduras\""
        + "          }"
        + "        }"
        + "      }]"
        + "    }"
        + "  }]"
        + "}]}";
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    ArgumentCaptor<IngestCommand> captor = ArgumentCaptor.forClass(IngestCommand.class);
    verify(ingest).ingest(captor.capture());
    IngestCommand cmd = captor.getValue();
    org.assertj.core.api.Assertions.assertThat(cmd.text()).isNull();
    org.assertj.core.api.Assertions.assertThat(cmd.audio()).isNull();
    org.assertj.core.api.Assertions.assertThat(cmd.catalogSelection()).isNotNull();
    org.assertj.core.api.Assertions.assertThat(cmd.catalogSelection().productRetailerId())
        .isEqualTo("menu-lunes-lentejas-arroz");
    org.assertj.core.api.Assertions.assertThat(cmd.catalogSelection().title())
        .isEqualTo("Lentejas com Arroz");
  }

  @Test
  void flowCompletionForwardsFormattedSurveyAnswers() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);

    String payload = "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"PNID_7\"},"
        + "      \"messages\":[{"
        + "        \"id\":\"wamid.J\","
        + "        \"from\":\"5511999999999\","
        + "        \"type\":\"interactive\","
        + "        \"interactive\":{"
        + "          \"type\":\"nfm_reply\","
        + "          \"nfm_reply\":{"
        + "            \"name\":\"flow\","
        + "            \"body\":\"Sent\","
        + "            \"response_json\":\"{\\\"flow_token\\\":\\\"survey:conv-1\\\","
        +                "\\\"screen_modelo\\\":\\\"ambas\\\","
        +                "\\\"screen_platos\\\":[\\\"feijoada\\\",\\\"moqueca\\\"]}\""
        + "          }"
        + "        }"
        + "      }]"
        + "    }"
        + "  }]"
        + "}]}";
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    ArgumentCaptor<IngestCommand> captor = ArgumentCaptor.forClass(IngestCommand.class);
    verify(ingest).ingest(captor.capture());
    IngestCommand cmd = captor.getValue();
    org.assertj.core.api.Assertions.assertThat(cmd.flowResponse())
        .contains("Modelo: ambas")
        .contains("Platos: feijoada, moqueca")
        .doesNotContain("flow_token");
    org.assertj.core.api.Assertions.assertThat(cmd.text()).isNull();
    org.assertj.core.api.Assertions.assertThat(cmd.catalogSelection()).isNull();
  }

  @Test
  void cartOrderForwardsLineItemsAsOrderPayload() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);

    String payload = "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"PNID_7\"},"
        + "      \"messages\":[{"
        + "        \"id\":\"wamid.J\","
        + "        \"from\":\"5511999999999\","
        + "        \"type\":\"order\","
        + "        \"order\":{"
        + "          \"catalog_id\":\"817104641050146\","
        + "          \"text\":\"Por favor entregar antes de las 14h\","
        + "          \"product_items\":["
        + "            {\"product_retailer_id\":\"menu-martes-estrogonofe-frango\",\"quantity\":2,\"item_price\":10.0,\"currency\":\"EUR\"},"
        + "            {\"product_retailer_id\":\"extra-pudim-de-leite\",\"quantity\":1,\"item_price\":4.0,\"currency\":\"EUR\"}"
        + "          ]"
        + "        }"
        + "      }]"
        + "    }"
        + "  }]"
        + "}]}";
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    ArgumentCaptor<IngestCommand> captor = ArgumentCaptor.forClass(IngestCommand.class);
    verify(ingest).ingest(captor.capture());
    IngestCommand cmd = captor.getValue();
    org.assertj.core.api.Assertions.assertThat(cmd.text()).isNull();
    org.assertj.core.api.Assertions.assertThat(cmd.audio()).isNull();
    org.assertj.core.api.Assertions.assertThat(cmd.catalogSelection()).isNull();
    org.assertj.core.api.Assertions.assertThat(cmd.order()).isNotNull();
    org.assertj.core.api.Assertions.assertThat(cmd.order().catalogId()).isEqualTo("817104641050146");
    org.assertj.core.api.Assertions.assertThat(cmd.order().note())
        .isEqualTo("Por favor entregar antes de las 14h");
    org.assertj.core.api.Assertions.assertThat(cmd.order().currency()).isEqualTo("EUR");
    org.assertj.core.api.Assertions.assertThat(cmd.order().items()).hasSize(2);
    org.assertj.core.api.Assertions.assertThat(cmd.order().items().get(0).productRetailerId())
        .isEqualTo("menu-martes-estrogonofe-frango");
    org.assertj.core.api.Assertions.assertThat(cmd.order().items().get(0).quantity()).isEqualTo(2);
    org.assertj.core.api.Assertions.assertThat(cmd.order().items().get(0).unitPrice()).isEqualTo(10.0);
  }

  @Test
  void statusEventsAreIgnoredWithout4xxResponse() throws Exception {
    String payload = "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"PNID_3\"},"
        + "      \"statuses\":[{\"id\":\"wamid.X\",\"status\":\"delivered\"}]"
        + "    }"
        + "  }]"
        + "}]}";
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    verify(ingest, never()).ingest(any());
  }

  @Test
  void multipleMessagesInOneEnvelopeAreEachIngested() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);

    String payload = "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"PNID_4\"},"
        + "      \"messages\":["
        + "        {\"id\":\"wamid.F\",\"from\":\"5511999999999\",\"type\":\"text\",\"text\":{\"body\":\"one\"}},"
        + "        {\"id\":\"wamid.G\",\"from\":\"5512888888888\",\"type\":\"text\",\"text\":{\"body\":\"two\"}}"
        + "      ]"
        + "    }"
        + "  }]"
        + "}]}";
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    verify(ingest, times(2)).ingest(any());
  }

  @Test
  void ingestExceptionDoesNotPropagateAndStillReturns200() throws Exception {
    when(ingest.ingest(any())).thenThrow(new RuntimeException("boom"));

    String payload = textPayload("PNID_5", "wamid.H", "5511999999999", "hi");
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ok").value(true));
  }

  // ── statuses events ─────────────────────────────────────────────────────────

  @Test
  void statusesEventForwardsWamidAndMappedStatus() throws Exception {
    String payload = statusesPayload("wamid.X", "delivered");
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    ArgumentCaptor<Command> captor = ArgumentCaptor.forClass(Command.class);
    verify(updateDeliveryStatus).update(captor.capture());
    Command captured = captor.getValue();
    org.assertj.core.api.Assertions.assertThat(captured.wabaMessageId()).isEqualTo("wamid.X");
    org.assertj.core.api.Assertions.assertThat(captured.status())
        .isEqualTo(MessageDeliveryStatus.DELIVERED);
  }

  @Test
  void failedStatusForwardsFailureReasonFromErrors() throws Exception {
    String payload = failedStatusPayload(
        "wamid.F", 131047, "Re-engagement message",
        "Message failed to send because more than 24 hours have passed.");
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    ArgumentCaptor<Command> captor = ArgumentCaptor.forClass(Command.class);
    verify(updateDeliveryStatus).update(captor.capture());
    Command captured = captor.getValue();
    org.assertj.core.api.Assertions.assertThat(captured.status())
        .isEqualTo(MessageDeliveryStatus.FAILED);
    org.assertj.core.api.Assertions.assertThat(captured.failureReason())
        .contains("131047")
        .contains("24 hours");
  }

  @Test
  void failedStatusIsLoggedWithWamidAndMetaReason(CapturedOutput output) throws Exception {
    postSigned(failedStatusPayload("wamid.F", 131042, "Business eligibility payment issue",
        "Message failed to send because there were one or more errors related to your payment method."));

    org.assertj.core.api.Assertions.assertThat(output.getOut())
        .contains("[WABA Webhook] delivery failed id=wamid.F reason=131042: Message failed to send");
  }

  @Test
  void deliveredStatusIsNotLoggedAsAFailure(CapturedOutput output) throws Exception {
    postSigned(statusesPayload("wamid.D", "delivered"));

    org.assertj.core.api.Assertions.assertThat(output.getOut()).doesNotContain("delivery failed");
  }

  @Test
  void failedStatusWithoutErrorsIsLoggedWithAnUnknownReason(CapturedOutput output) throws Exception {
    postSigned(statusesPayload("wamid.E", "failed"));

    org.assertj.core.api.Assertions.assertThat(output.getOut())
        .contains("[WABA Webhook] delivery failed id=wamid.E reason=unknown");
  }

  @Test
  void failedStatusIsLoggedEvenWhenTheStoreUpdateThrows(CapturedOutput output) throws Exception {
    org.mockito.Mockito.doThrow(new IllegalStateException("db down"))
        .when(updateDeliveryStatus).update(any());

    postSigned(failedStatusPayload("wamid.T", 131026, "Message undeliverable", "Receiver incapable"));

    org.assertj.core.api.Assertions.assertThat(output.getOut())
        .contains("[WABA Webhook] delivery failed id=wamid.T reason=131026: Receiver incapable")
        .contains("status update failed for wamid.T");
  }

  @Test
  void statusesEventIgnoresUnknownStatusString() throws Exception {
    String payload = statusesPayload("wamid.X", "queued");
    String signature = "sha256=" + hmacHex("app-secret-bytes", payload);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(payload))
        .andExpect(status().isOk());

    verify(updateDeliveryStatus, never()).update(any());
  }

  @Test
  void contactProfileNameIsForwardedWithTheMessage() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);
    String payload = "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{\"changes\":[{\"field\":\"messages\",\"value\":{"
        + "\"metadata\":{\"phone_number_id\":\"PNID_1\"},"
        + "\"contacts\":[{\"wa_id\":\"5511999999999\",\"profile\":{\"name\":\"Marta\"}}],"
        + "\"messages\":[{\"id\":\"wamid.N\",\"from\":\"5511999999999\",\"type\":\"text\","
        + "\"text\":{\"body\":\"hola\"}}]"
        + "}}]}]}";
    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha256=" + hmacHex("app-secret-bytes", payload))
            .content(payload))
        .andExpect(status().isOk());

    ArgumentCaptor<IngestCommand> captor = ArgumentCaptor.forClass(IngestCommand.class);
    verify(ingest).ingest(captor.capture());
    org.assertj.core.api.Assertions.assertThat(captor.getValue().contactName()).isEqualTo("Marta");
  }

  @Test
  void missingContactsBlockYieldsANullContactName() throws Exception {
    when(ingest.ingest(any())).thenReturn(IngestResult.REPLIED);
    String payload = textPayload("PNID_1", "wamid.M", "5511999999999", "hola");
    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha256=" + hmacHex("app-secret-bytes", payload))
            .content(payload))
        .andExpect(status().isOk());
    ArgumentCaptor<IngestCommand> captor = ArgumentCaptor.forClass(IngestCommand.class);
    verify(ingest).ingest(captor.capture());
    org.assertj.core.api.Assertions.assertThat(captor.getValue().contactName()).isNull();
  }

  // ── smb_app_state_sync ──────────────────────────────────────────────────────

  @Test
  void stateSyncEntriesReachTheSyncUseCase() throws Exception {
    when(syncPhoneContacts.apply(any()))
        .thenReturn(new com.expressai.application.port.in.SyncPhoneContactsUseCase.Result(1, 0));
    String body = "{\"object\":\"whatsapp_business_account\",\"entry\":[{\"id\":\"WABA_1\",\"changes\":[{\"field\":\"smb_app_state_sync\","
        + "\"value\":{\"messaging_product\":\"whatsapp\",\"metadata\":{\"display_phone_number\":\"34999000111\",\"phone_number_id\":\"PNID_1\"},"
        + "\"state_sync\":[{\"type\":\"contact\",\"contact\":{\"full_name\":\"Mamá\",\"first_name\":\"Mamá\",\"phone_number\":\"34600111222\"},"
        + "\"action\":\"add\",\"metadata\":{\"timestamp\":\"1757412000\"}},"
        + "{\"type\":\"message\",\"contact\":{\"phone_number\":\"34600111224\"},"
        + "\"action\":\"add\",\"metadata\":{\"timestamp\":\"1757412002\"}},"
        + "{\"type\":\"contact\",\"contact\":{\"full_name\":\"No Phone\"},"
        + "\"action\":\"add\",\"metadata\":{\"timestamp\":\"1757412003\"}},"
        + "{\"type\":\"contact\",\"contact\":{\"phone_number\":\"34600111223\"},\"action\":\"remove\",\"metadata\":{\"timestamp\":\"1757412001\"}}]}}]}]}";
    String signature = "sha256=" + hmacHex("app-secret-bytes", body);

    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", signature)
            .content(body))
        .andExpect(status().isOk());

    ArgumentCaptor<com.expressai.application.port.in.SyncPhoneContactsUseCase.Command> cap =
        ArgumentCaptor.forClass(com.expressai.application.port.in.SyncPhoneContactsUseCase.Command.class);
    verify(syncPhoneContacts).apply(cap.capture());
    org.assertj.core.api.Assertions.assertThat(cap.getValue().phoneNumberId()).isEqualTo("PNID_1");
    org.assertj.core.api.Assertions.assertThat(cap.getValue().changes()).hasSize(2);
    org.assertj.core.api.Assertions.assertThat(cap.getValue().changes().get(0).fullName())
        .isEqualTo("Mamá");
    org.assertj.core.api.Assertions.assertThat(cap.getValue().changes().get(0).action())
        .isEqualTo(com.expressai.application.port.in.SyncPhoneContactsUseCase.Action.ADD);
    org.assertj.core.api.Assertions.assertThat(cap.getValue().changes().get(1).action())
        .isEqualTo(com.expressai.application.port.in.SyncPhoneContactsUseCase.Action.REMOVE);
  }

  // ── Helpers ─────────────────────────────────────────────────────────────────

  private void postSigned(String payload) throws Exception {
    mvc.perform(post("/api/webhooks/whatsapp")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Hub-Signature-256", "sha256=" + hmacHex("app-secret-bytes", payload))
            .content(payload))
        .andExpect(status().isOk());
  }

  private static String statusesPayload(String wamid, String status) {
    return "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"PNID_X\"},"
        + "      \"statuses\":[{"
        + "        \"id\":\"" + wamid + "\","
        + "        \"status\":\"" + status + "\","
        + "        \"timestamp\":\"1716200000\","
        + "        \"recipient_id\":\"5511999999999\""
        + "      }]"
        + "    }"
        + "  }]"
        + "}]}";
  }

  private static String failedStatusPayload(String wamid, int code, String title, String details) {
    return "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"PNID_X\"},"
        + "      \"statuses\":[{"
        + "        \"id\":\"" + wamid + "\","
        + "        \"status\":\"failed\","
        + "        \"timestamp\":\"1716200000\","
        + "        \"recipient_id\":\"5511999999999\","
        + "        \"errors\":[{"
        + "          \"code\":" + code + ","
        + "          \"title\":\"" + title + "\","
        + "          \"error_data\":{\"details\":\"" + details + "\"}"
        + "        }]"
        + "      }]"
        + "    }"
        + "  }]"
        + "}]}";
  }

  private static String textPayload(String pnid, String wamid, String from, String body) {
    return "{"
        + "\"object\":\"whatsapp_business_account\","
        + "\"entry\":[{"
        + "  \"changes\":[{"
        + "    \"field\":\"messages\","
        + "    \"value\":{"
        + "      \"metadata\":{\"phone_number_id\":\"" + pnid + "\"},"
        + "      \"messages\":[{"
        + "        \"id\":\"" + wamid + "\","
        + "        \"from\":\"" + from + "\","
        + "        \"type\":\"text\","
        + "        \"text\":{\"body\":\"" + body + "\"}"
        + "      }]"
        + "    }"
        + "  }]"
        + "}]}";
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
