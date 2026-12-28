package com.expressai.external.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.AudioMedia;
import com.expressai.application.port.out.WhatsappGateway.ReplyButton;
import com.expressai.application.port.out.WhatsappGateway.ProductListMessage;
import com.expressai.application.port.out.WhatsappGateway.ProductListSection;
import com.expressai.application.port.out.WhatsappGateway.ProductMessage;
import com.expressai.domain.valuetype.WhatsappJid;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class WabaWhatsappGatewayTest {

  private static final String API_VERSION = "v21.0";

  private RestTemplate graphTemplate;
  private RestTemplate mediaTemplate;
  private MockRestServiceServer graphServer;
  private MockRestServiceServer mediaServer;
  private WhatsappGateway gateway;

  @BeforeEach
  void setUp() {
    graphTemplate = new RestTemplate();
    mediaTemplate = new RestTemplate();
    graphServer = MockRestServiceServer.bindTo(graphTemplate).build();
    mediaServer = MockRestServiceServer.bindTo(mediaTemplate).build();

    RestClient graphClient = RestClient.builder()
        .baseUrl("https://graph.facebook.test")
        .defaultHeader("Authorization", "Bearer waba-test-token")
        .requestFactory(graphTemplate.getRequestFactory())
        .build();
    RestClient mediaClient = RestClient.builder()
        .defaultHeader("Authorization", "Bearer waba-test-token")
        .requestFactory(mediaTemplate.getRequestFactory())
        .build();

    gateway = new WabaWhatsappGateway(graphClient, mediaClient, API_VERSION);
  }

  @Test
  void sendsNativeReplyButtonsWithTheirPayloadIds() {
    graphServer.expect(requestTo("https://graph.facebook.test/v21.0/PN/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("""
            {"messaging_product":"whatsapp","to":"5511999999999","type":"interactive",
             "interactive":{"type":"button","body":{"text":"Proposal"},"action":{"buttons":[
               {"type":"reply","reply":{"id":"OWNER_APPROVE:p1","title":"Approve"}},
               {"type":"reply","reply":{"id":"OWNER_DECLINE:p1","title":"Decline"}}
             ]}}}
            """))
        .andRespond(withSuccess("{\"messages\":[{\"id\":\"wamid.buttons\"}]}", MediaType.APPLICATION_JSON));

    assertThat(gateway.sendReplyButtons("PN", WhatsappJid.of("5511999999999@s.whatsapp.net"),
        "Proposal", List.of(new ReplyButton("OWNER_APPROVE:p1", "Approve"),
            new ReplyButton("OWNER_DECLINE:p1", "Decline")))).isEqualTo("wamid.buttons");
    graphServer.verify();
  }

  @Test
  void rejectsInvalidButtonCountTitleAndBodyBeforeSending() {
    WhatsappJid to = WhatsappJid.of("5511999999999@s.whatsapp.net");
    ReplyButton button = new ReplyButton("id", "Approve");
    assertThatThrownBy(() -> gateway.sendReplyButtons("PN", to, "body", List.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> gateway.sendReplyButtons("PN", to, "body",
        List.of(button, button, button, button))).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> gateway.sendReplyButtons("PN", to, "body",
        List.of(new ReplyButton("id", "x".repeat(21))))).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> gateway.sendReplyButtons("PN", to, "x".repeat(1025), List.of(button)))
        .isInstanceOf(IllegalArgumentException.class);
    graphServer.expect(requestTo("https://graph.facebook.test/v21.0/PN/messages"))
        .andRespond(withSuccess("{\"messages\":[{\"id\":\"wamid.max\"}]}", MediaType.APPLICATION_JSON));
    gateway.sendReplyButtons("PN", to, "x".repeat(1024), List.of(button,
        new ReplyButton("b", "x".repeat(20)), new ReplyButton("c", "Decline")));
    graphServer.verify();
  }

  @Test
  void sendTextPostsToGraphAndReturnsWamid() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer waba-test-token"))
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(content().json("{"
            + "\"messaging_product\":\"whatsapp\","
            + "\"to\":\"5511999999999\","
            + "\"type\":\"text\","
            + "\"text\":{\"body\":\"hi there\"}}"))
        .andRespond(withSuccess(
            "{\"messaging_product\":\"whatsapp\","
                + "\"contacts\":[{\"input\":\"5511999999999\",\"wa_id\":\"5511999999999\"}],"
                + "\"messages\":[{\"id\":\"wamid.HBgN...\"}]}",
            MediaType.APPLICATION_JSON));

    String wamid = gateway.sendText(
        "PHONE_NUMBER_ID_123",
        WhatsappJid.of("5511999999999@s.whatsapp.net"),
        "hi there");

    assertThat(wamid).isEqualTo("wamid.HBgN...");
    graphServer.verify();
  }

  @Test
  void sendTextStripsLeadingPlusFromE164() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/messages"))
        .andExpect(content().json("{\"to\":\"14155550100\"}"))
        .andRespond(withSuccess(
            "{\"messages\":[{\"id\":\"wamid.x\"}]}", MediaType.APPLICATION_JSON));

    gateway.sendText(
        "PHONE_NUMBER_ID_123",
        WhatsappJid.of("14155550100@s.whatsapp.net"),
        "hello");

    graphServer.verify();
  }

  @Test
  void sendProductListPostsInteractiveProductListPayload() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer waba-test-token"))
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(content().json("{"
            + "\"messaging_product\":\"whatsapp\","
            + "\"to\":\"34600000091\","
            + "\"type\":\"interactive\","
            + "\"interactive\":{"
            +   "\"type\":\"product_list\","
            +   "\"header\":{\"type\":\"text\",\"text\":\"Menú de hoy\"},"
            +   "\"body\":{\"text\":\"Elige tu plato y extras.\"},"
            +   "\"footer\":{\"text\":\"Mi'u Marmitas\"},"
            +   "\"action\":{"
            +     "\"catalog_id\":\"817104641050146\","
            +     "\"sections\":["
            +       "{\"title\":\"Platos\",\"product_items\":["
            +         "{\"product_retailer_id\":\"menu-lunes-lentejas-arroz\"},"
            +         "{\"product_retailer_id\":\"menu-lunes-lentejas-veganas\"}"
            +       "]},"
            +       "{\"title\":\"Extras\",\"product_items\":["
            +         "{\"product_retailer_id\":\"extra-pudim-de-leite\"},"
            +         "{\"product_retailer_id\":\"extra-zumo-natural\"}"
            +       "]}"
            +     "]"
            +   "}"
            + "}"
            + "}"))
        .andRespond(withSuccess(
            "{\"messages\":[{\"id\":\"wamid.product_list\"}]}",
            MediaType.APPLICATION_JSON));

    String wamid = gateway.sendProductList(
        "PHONE_NUMBER_ID_123",
        WhatsappJid.of("34600000091@s.whatsapp.net"),
        new ProductListMessage(
            "817104641050146",
            "Menú de hoy",
            "Elige tu plato y extras.",
            "Mi'u Marmitas",
            List.of(
                new ProductListSection(
                    "Platos",
                    List.of("menu-lunes-lentejas-arroz", "menu-lunes-lentejas-veganas")),
                new ProductListSection(
                    "Extras",
                    List.of("extra-pudim-de-leite", "extra-zumo-natural")))));

    assertThat(wamid).isEqualTo("wamid.product_list");
    graphServer.verify();
  }

  @Test
  void sendProductPostsInteractiveProductPayload() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{"
            + "\"messaging_product\":\"whatsapp\","
            + "\"to\":\"34600000091\","
            + "\"type\":\"interactive\","
            + "\"interactive\":{"
            +   "\"type\":\"product\","
            +   "\"body\":{\"text\":\"Lentejas com Arroz\"},"
            +   "\"footer\":{\"text\":\"9€\"},"
            +   "\"action\":{"
            +     "\"catalog_id\":\"817104641050146\","
            +     "\"product_retailer_id\":\"menu-lunes-lentejas-arroz\""
            +   "}"
            + "}"
            + "}"))
        .andRespond(withSuccess(
            "{\"messages\":[{\"id\":\"wamid.product\"}]}",
            MediaType.APPLICATION_JSON));

    String wamid = gateway.sendProduct(
        "PHONE_NUMBER_ID_123",
        WhatsappJid.of("34600000091@s.whatsapp.net"),
        new ProductMessage(
            "817104641050146",
            "Lentejas com Arroz",
            "9€",
            "menu-lunes-lentejas-arroz"));

    assertThat(wamid).isEqualTo("wamid.product");
    graphServer.verify();
  }

  @Test
  void sendTemplatePostsTemplatePayloadWithBodyParams() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{"
            + "\"messaging_product\":\"whatsapp\","
            + "\"to\":\"34600000091\","
            + "\"type\":\"template\","
            + "\"template\":{"
            +   "\"name\":\"daily_menu_reminder\","
            +   "\"language\":{\"code\":\"es_ES\"},"
            +   "\"components\":["
            +     "{\"type\":\"body\",\"parameters\":["
            +       "{\"type\":\"text\",\"text\":\"María\"},"
            +       "{\"type\":\"text\",\"text\":\"paella\"}"
            +     "]}"
            +   "]"
            + "}"
            + "}"))
        .andRespond(withSuccess(
            "{\"messages\":[{\"id\":\"wamid.template\"}]}", MediaType.APPLICATION_JSON));

    String wamid = gateway.sendTemplate(
        "PHONE_NUMBER_ID_123",
        WhatsappJid.of("34600000091@s.whatsapp.net"),
        new WhatsappGateway.TemplateMessage(
            "daily_menu_reminder", "es_ES", List.of(), List.of("María", "paella")));

    assertThat(wamid).isEqualTo("wamid.template");
    graphServer.verify();
  }

  @Test
  void sendTemplateAttachesQuickReplyButtonPayloads() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{"
            + "\"template\":{"
            +   "\"name\":\"batch_preorder_daily\","
            +   "\"components\":["
            +     "{\"type\":\"body\",\"parameters\":[{\"type\":\"text\",\"text\":\"Strogonoff\"}]},"
            +     "{\"type\":\"button\",\"sub_type\":\"quick_reply\",\"index\":\"0\","
            +       "\"parameters\":[{\"type\":\"payload\",\"payload\":\"PLEDGE_1\"}]},"
            +     "{\"type\":\"button\",\"sub_type\":\"quick_reply\",\"index\":\"1\","
            +       "\"parameters\":[{\"type\":\"payload\",\"payload\":\"PLEDGE_2\"}]}"
            +   "]"
            + "}"
            + "}"))
        .andRespond(withSuccess(
            "{\"messages\":[{\"id\":\"wamid.batch\"}]}", MediaType.APPLICATION_JSON));

    String wamid = gateway.sendTemplate(
        "PHONE_NUMBER_ID_123",
        WhatsappJid.of("34600000091@s.whatsapp.net"),
        new WhatsappGateway.TemplateMessage(
            "batch_preorder_daily", "es_ES", List.of(), List.of("Strogonoff"),
            List.of("PLEDGE_1", "PLEDGE_2")));

    assertThat(wamid).isEqualTo("wamid.batch");
    graphServer.verify();
  }

  @Test
  void sendTemplateAttachesTheCodeToTheCopyCodeButton() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{"
            + "\"template\":{"
            +   "\"name\":\"fl_login_code\","
            +   "\"language\":{\"code\":\"es_ES\"},"
            +   "\"components\":["
            +     "{\"type\":\"body\",\"parameters\":[{\"type\":\"text\",\"text\":\"483920\"}]},"
            +     "{\"type\":\"button\",\"sub_type\":\"url\",\"index\":\"0\","
            +       "\"parameters\":[{\"type\":\"text\",\"text\":\"483920\"}]}"
            +   "]"
            + "}"
            + "}"))
        .andRespond(withSuccess(
            "{\"messages\":[{\"id\":\"wamid.otp\"}]}", MediaType.APPLICATION_JSON));

    String wamid = gateway.sendTemplate(
        "PHONE_NUMBER_ID_123",
        WhatsappJid.of("34600000091@s.whatsapp.net"),
        new WhatsappGateway.TemplateMessage(
            "fl_login_code", "es_ES", List.of(), List.of("483920"), List.of(), null,
            List.of("483920")));

    assertThat(wamid).isEqualTo("wamid.otp");
    graphServer.verify();
  }

  @Test
  void sendTemplateWithoutButtonParametersAddsNoUrlButtonComponent() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(request -> assertThat(
            ((org.springframework.mock.http.client.MockClientHttpRequest) request).getBodyAsString())
            .doesNotContain("\"sub_type\":\"url\""))
        .andRespond(withSuccess(
            "{\"messages\":[{\"id\":\"wamid.plain\"}]}", MediaType.APPLICATION_JSON));

    gateway.sendTemplate(
        "PHONE_NUMBER_ID_123",
        WhatsappJid.of("34600000091@s.whatsapp.net"),
        new WhatsappGateway.TemplateMessage(
            "daily_menu_reminder", "es_ES", List.of(), List.of("María", "paella")));

    graphServer.verify();
  }

  @Test
  void sendTemplateSkipsBlankButtonParameters() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(request -> assertThat(
            ((org.springframework.mock.http.client.MockClientHttpRequest) request).getBodyAsString())
            .doesNotContain("\"sub_type\":\"url\""))
        .andRespond(withSuccess(
            "{\"messages\":[{\"id\":\"wamid.blank\"}]}", MediaType.APPLICATION_JSON));

    gateway.sendTemplate(
        "PHONE_NUMBER_ID_123",
        WhatsappJid.of("34600000091@s.whatsapp.net"),
        new WhatsappGateway.TemplateMessage(
            "fl_login_code", "es_ES", List.of(), List.of("483920"), List.of(), null,
            java.util.Arrays.asList(" ", null)));

    graphServer.verify();
  }

  @Test
  void sendTemplateAttachesImageHeaderParameterByMediaId() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{"
            + "\"type\":\"template\","
            + "\"template\":{"
            +   "\"name\":\"promo_img\","
            +   "\"components\":["
            +     "{\"type\":\"header\",\"parameters\":["
            +       "{\"type\":\"image\",\"image\":{\"id\":\"media_77\"}}"
            +     "]},"
            +     "{\"type\":\"body\",\"parameters\":[{\"type\":\"text\",\"text\":\"Ana\"}]}"
            +   "]"
            + "}"
            + "}"))
        .andRespond(withSuccess(
            "{\"messages\":[{\"id\":\"wamid.img\"}]}", MediaType.APPLICATION_JSON));

    String wamid = gateway.sendTemplate(
        "PHONE_NUMBER_ID_123",
        WhatsappJid.of("34600000091@s.whatsapp.net"),
        new WhatsappGateway.TemplateMessage(
            "promo_img", "es_ES", List.of(), List.of("Ana"), List.of(), "media_77"));

    assertThat(wamid).isEqualTo("wamid.img");
    graphServer.verify();
  }

  @Test
  void sendFlowPostsInteractiveFlowPayload() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer waba-test-token"))
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(content().json("{"
            + "\"messaging_product\":\"whatsapp\","
            + "\"to\":\"34600000091\","
            + "\"type\":\"interactive\","
            + "\"interactive\":{"
            +   "\"type\":\"flow\","
            +   "\"header\":{\"type\":\"text\",\"text\":\"Encuesta Mi'u\"},"
            +   "\"body\":{\"text\":\"Pulsa para empezar.\"},"
            +   "\"action\":{"
            +     "\"name\":\"flow\","
            +     "\"parameters\":{"
            +       "\"flow_message_version\":\"3\","
            +       "\"flow_token\":\"survey:conv-1\","
            +       "\"flow_id\":\"2301089760635298\","
            +       "\"flow_cta\":\"Empezar\","
            +       "\"flow_action\":\"navigate\","
            +       "\"flow_action_payload\":{\"screen\":\"MODELO\"}"
            +     "}"
            +   "}"
            + "}"
            + "}"))
        .andRespond(withSuccess(
            "{\"messages\":[{\"id\":\"wamid.flow\"}]}", MediaType.APPLICATION_JSON));

    String wamid = gateway.sendFlow(
        "PHONE_NUMBER_ID_123",
        WhatsappJid.of("34600000091@s.whatsapp.net"),
        new WhatsappGateway.FlowMessage(
            "2301089760635298", "survey:conv-1", "Empezar", "Encuesta Mi'u",
            "Pulsa para empezar.", null, "MODELO"));

    assertThat(wamid).isEqualTo("wamid.flow");
    graphServer.verify();
  }

  @Test
  void fetchAudioMediaResolvesUrlThenDownloadsBytes() {
    String mediaUrl = "https://lookaside.fbsbx.test/whatsapp_business/attachments/?mid=abc";
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/MEDIA_ID_42"))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer waba-test-token"))
        .andRespond(withSuccess(
            "{\"messaging_product\":\"whatsapp\","
                + "\"url\":\"" + mediaUrl + "\","
                + "\"mime_type\":\"audio/ogg; codecs=opus\","
                + "\"id\":\"MEDIA_ID_42\"}",
            MediaType.APPLICATION_JSON));

    byte[] audioBytes = "RIFFMOCK".getBytes();
    mediaServer.expect(requestTo(mediaUrl))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer waba-test-token"))
        .andRespond(withSuccess(audioBytes, MediaType.APPLICATION_OCTET_STREAM));

    AudioMedia media = gateway.fetchAudioMedia("PHONE_NUMBER_ID_123", "MEDIA_ID_42");

    assertThat(media.mimetype()).isEqualTo("audio/ogg; codecs=opus");
    assertThat(media.base64()).isEqualTo(Base64.getEncoder().encodeToString(audioBytes));
    graphServer.verify();
    mediaServer.verify();
  }

  @Test
  void fetchAudioMediaThrowsWhenGraphReturnsNoUrl() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/MEDIA_ID_99"))
        .andRespond(withSuccess(
            "{\"messaging_product\":\"whatsapp\",\"id\":\"MEDIA_ID_99\"}",
            MediaType.APPLICATION_JSON));

    org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            gateway.fetchAudioMedia("PHONE_NUMBER_ID_123", "MEDIA_ID_99"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("MEDIA_ID_99");
  }

  @Test
  void fetchMediaResolvesUrlThenReturnsRawBytes() {
    String mediaUrl = "https://lookaside.fbsbx.test/whatsapp_business/attachments/?mid=img1";
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/MEDIA_IMG_1"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"messaging_product\":\"whatsapp\","
                + "\"url\":\"" + mediaUrl + "\","
                + "\"mime_type\":\"image/jpeg\","
                + "\"id\":\"MEDIA_IMG_1\"}",
            MediaType.APPLICATION_JSON));

    byte[] imageBytes = "JPEGMOCK".getBytes();
    mediaServer.expect(requestTo(mediaUrl))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer waba-test-token"))
        .andRespond(withSuccess(imageBytes, MediaType.APPLICATION_OCTET_STREAM));

    WhatsappGateway.MediaDownload media = gateway.fetchMedia("PHONE_NUMBER_ID_123", "MEDIA_IMG_1");

    assertThat(media.mimetype()).isEqualTo("image/jpeg");
    assertThat(media.bytes()).isEqualTo(imageBytes);
    graphServer.verify();
    mediaServer.verify();
  }

  @Test
  void uploadMediaPostsMultipartAndReturnsMediaId() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/media"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer waba-test-token"))
        .andExpect(request -> {
          String contentType = String.valueOf(request.getHeaders().getContentType());
          assertThat(contentType).startsWith("multipart/form-data");
        })
        .andRespond(withSuccess("{\"id\":\"MEDIA_UP_7\"}", MediaType.APPLICATION_JSON));

    String mediaId = gateway.uploadMedia(
        "PHONE_NUMBER_ID_123", "JPEGMOCK".getBytes(), "image/jpeg", "photo.jpg");

    assertThat(mediaId).isEqualTo("MEDIA_UP_7");
    graphServer.verify();
  }

  @Test
  void sendImagePostsImagePayloadWithCaption() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{"
            + "\"messaging_product\":\"whatsapp\","
            + "\"to\":\"34600000091\","
            + "\"type\":\"image\","
            + "\"image\":{\"id\":\"MEDIA_UP_7\",\"caption\":\"el menú de hoy\"}}"))
        .andRespond(withSuccess(
            "{\"messages\":[{\"id\":\"wamid.img\"}]}", MediaType.APPLICATION_JSON));

    String wamid = gateway.sendImage(
        "PHONE_NUMBER_ID_123",
        WhatsappJid.of("34600000091@s.whatsapp.net"),
        "MEDIA_UP_7",
        "el menú de hoy");

    assertThat(wamid).isEqualTo("wamid.img");
    graphServer.verify();
  }

  @Test
  void sendDocumentPostsDocumentPayloadWithFilenameAndOmitsBlankCaption() {
    graphServer.expect(requestTo(
            "https://graph.facebook.test/v21.0/PHONE_NUMBER_ID_123/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{"
            + "\"messaging_product\":\"whatsapp\","
            + "\"to\":\"34600000091\","
            + "\"type\":\"document\","
            + "\"document\":{\"id\":\"MEDIA_DOC_3\",\"filename\":\"factura.pdf\"}}"))
        .andExpect(content().string(org.hamcrest.Matchers.not(
            org.hamcrest.Matchers.containsString("caption"))))
        .andRespond(withSuccess(
            "{\"messages\":[{\"id\":\"wamid.doc\"}]}", MediaType.APPLICATION_JSON));

    String wamid = gateway.sendDocument(
        "PHONE_NUMBER_ID_123",
        WhatsappJid.of("34600000091@s.whatsapp.net"),
        "MEDIA_DOC_3",
        null,
        "factura.pdf");

    assertThat(wamid).isEqualTo("wamid.doc");
    graphServer.verify();
  }

  private void ownerMetadata(int length, String mime) {
    graphServer.expect(requestTo("https://graph.facebook.test/v21.0/media?phone_number_id=PN"))
        .andRespond(withSuccess("""
            {"url":"https://media.test/file","mime_type":"%s","file_size":%d}
            """.formatted(mime, length), MediaType.APPLICATION_JSON));
  }

  @Test
  void checksOwnerFileMetadataBeforeRequestingBytes() {
    ownerMetadata(6, "text/plain");
    ownerMetadata(3, "application/pdf");
    for (int i = 0; i < 2; i++) {
      assertThatThrownBy(() -> gateway.fetchOwnerMedia("PN", "media", "text/plain", 5))
          .isInstanceOf(IllegalArgumentException.class);
    }
    graphServer.verify();
    mediaServer.verify();
  }

  @Test
  void checksDownloadedTypeAndExactLength() {
    for (int i = 0; i < 3; i++) ownerMetadata(3, "text/plain");
    mediaServer.expect(requestTo("https://media.test/file"))
        .andRespond(withSuccess("too long", MediaType.TEXT_PLAIN));
    mediaServer.expect(requestTo("https://media.test/file"))
        .andRespond(withSuccess("abc", MediaType.APPLICATION_PDF));
    mediaServer.expect(requestTo("https://media.test/file"))
        .andRespond(withSuccess("abc", MediaType.TEXT_PLAIN));
    for (int i = 0; i < 2; i++) {
      assertThatThrownBy(() -> gateway.fetchOwnerMedia("PN", "media", "text/plain", 5))
          .isInstanceOf(IllegalArgumentException.class);
    }
    assertThat(gateway.fetchOwnerMedia("PN", "media", "text/plain", 5).bytes())
        .containsExactly(97, 98, 99);
    graphServer.verify();
    mediaServer.verify();
  }
}
