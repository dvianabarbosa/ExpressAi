package com.expressai.application.port.out;

import com.expressai.domain.valuetype.WhatsappJid;
import java.util.List;

/**
 * Outbound port for sending WhatsApp messages and fetching incoming media. Backed by the
 * official WhatsApp Business Cloud API (WABA) — phone numbers are pre-provisioned in Meta
 * Business Manager, so there is no instance/pairing lifecycle here. Webhooks are configured
 * once in the Meta dashboard, not per-bot via the API.
 */
public interface WhatsappGateway {

  /** Sends a text message via the bot's WABA phone number. Returns the WABA message id
   *  (a {@code wamid.*}) so the caller can correlate echoes/statuses if needed. */
  String sendText(String phoneNumberId, WhatsappJid to, String text);

  int BUTTON_BODY_LIMIT = 1024;

  record ReplyButton(String id, String title) {}

  /** One to three reply buttons, each with a title of at most 20 characters. */
  String sendReplyButtons(String phoneNumberId, WhatsappJid to, String body,
      List<ReplyButton> buttons);

  /** Sends a WhatsApp catalog product list message. */
  String sendProductList(String phoneNumberId, WhatsappJid to, ProductListMessage message);

  /** Sends a single catalog product card. */
  String sendProduct(String phoneNumberId, WhatsappJid to, ProductMessage message);

  /** Sends a pre-approved message template — the only way to message a user outside the 24-hour
   *  customer-service window. Returns the {@code wamid}. The template must already be APPROVED on
   *  the WABA. */
  String sendTemplate(String phoneNumberId, WhatsappJid to, TemplateMessage message);

  /** {@link #sendTemplate} for callers that must tell Meta's refusals apart (the public template
   *  API): failures surface as {@link com.expressai.domain.exception.WhatsappSendException}
   *  carrying Meta's error code. Gateways without that detail just delegate. */
  default String sendTemplateClassified(
      String phoneNumberId, WhatsappJid to, TemplateMessage message) {
    return sendTemplate(phoneNumberId, to, message);
  }

  /** Sends an interactive WhatsApp Flow message (a published Flow rendered as a multi-screen form).
   *  Returns the {@code wamid}. The flow must already be PUBLISHED on the WABA. */
  String sendFlow(String phoneNumberId, WhatsappJid to, FlowMessage message);

  /** Sends a native interactive list message (up to 10 tappable rows behind one button). The
   *  customer's pick comes back in the webhook as {@code interactive.list_reply} carrying the
   *  row's {@code id}, which we surface as a {@link com.expressai.application.port.in
   *  .IngestIncomingWhatsappMessageUseCase.ButtonReply} payload. Returns the {@code wamid}. */
  String sendInteractiveList(String phoneNumberId, WhatsappJid to, ListMessage message);

  /** Fetches a binary media attachment for an inbound message. WABA delivers a {@code media_id}
   *  in the webhook payload; the gateway resolves that to a temporary download URL and returns
   *  the bytes (base64-encoded) plus their mimetype. */
  AudioMedia fetchAudioMedia(String phoneNumberId, String mediaId);

  /** Verify metadata and bound the stream before accepting a private owner upload. */
  default MediaDownload fetchOwnerMedia(String phoneNumberId, String mediaId,
      String expectedMime, int maxBytes) {
    throw new UnsupportedOperationException();
  }

  /** Raw-bytes variant of {@link #fetchAudioMedia}, for inbound images/documents that we archive
   *  to object storage (WhatsApp's download URLs expire after a few minutes). */
  MediaDownload fetchMedia(String phoneNumberId, String mediaId);

  /** Uploads media to WhatsApp ({@code POST /{phone-number-id}/media}) so it can be referenced by
   *  id in a subsequent image/document send. Returns the media id. */
  String uploadMedia(String phoneNumberId, byte[] bytes, String mimeType, String filename);

  /** Sends an image message referencing a previously-uploaded media id. Caption is optional.
   *  Returns the {@code wamid}. */
  String sendImage(String phoneNumberId, WhatsappJid to, String mediaId, String caption);

  /** Sends a document message referencing a previously-uploaded media id. Caption and filename
   *  (shown to the recipient) are optional. Returns the {@code wamid}. */
  String sendDocument(
      String phoneNumberId, WhatsappJid to, String mediaId, String caption, String filename);

  record ProductListMessage(
      String catalogId,
      String headerText,
      String bodyText,
      String footerText,
      List<ProductListSection> sections) {}

  record ProductListSection(String title, List<String> productRetailerIds) {}

  /** A native interactive list. {@code headerText}/{@code footerText} are optional (blank = omit);
   *  {@code buttonText} is the label of the button that opens the row picker (max 20 chars). */
  record ListMessage(
      String headerText,
      String bodyText,
      String footerText,
      String buttonText,
      List<ListSection> sections) {}

  record ListSection(String title, List<ListRow> rows) {}

  /** {@code id} (max 200 chars) round-trips as the {@code list_reply.id}; {@code description}
   *  is the optional second line under the row title (max 72 chars). */
  record ListRow(String id, String title, String description) {}

  record ProductMessage(
      String catalogId,
      String bodyText,
      String footerText,
      String productRetailerId) {}

  /** A template send. {@code headerParams}/{@code bodyParams} are the ordered text values that fill
   *  the template's {@code {{1}}, {{2}}, …} placeholders in the HEADER and BODY components; either
   *  may be empty when that component has no variables.
   *
   *  <p>{@code headerImageMediaId} is the previously-uploaded WhatsApp media id filling an IMAGE
   *  header — required on every send of an image-header template (Meta does not reuse the
   *  creation-time example). Null for text/no-header templates; mutually exclusive with
   *  {@code headerParams}.
   *
   *  <p>{@code quickReplyPayloads} attaches a custom payload to each quick-reply button by index
   *  (entry 0 → button index 0, …): WhatsApp returns this payload — not the button label — in the
   *  inbound {@code button} webhook when the customer taps. Blank/missing entries are skipped; an
   *  empty list leaves the template's buttons with their default behaviour.
   *
   *  <p>{@code buttonParams} are the text parameters of the template's URL/OTP button, by index
   *  (entry 0 → button 0). An Authentication template's copy-code button needs the one-time code
   *  here as well as in the body. */
  record TemplateMessage(
      String name,
      String languageCode,
      List<String> headerParams,
      List<String> bodyParams,
      List<String> quickReplyPayloads,
      String headerImageMediaId,
      List<String> buttonParams) {

    @Override public String toString() { return "WhatsApp template"; }

    public TemplateMessage {
      quickReplyPayloads = quickReplyPayloads == null ? List.of() : List.copyOf(quickReplyPayloads);
      // Not List.copyOf: a null entry is skipped by the adapter, and validated upstream.
      buttonParams = buttonParams == null ? List.of()
          : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(buttonParams));
      if (headerImageMediaId != null && headerParams != null && !headerParams.isEmpty()) {
        throw new IllegalArgumentException(
            "a template header is either an image or text variables, not both");
      }
    }

    public TemplateMessage(
        String name, String languageCode, List<String> headerParams, List<String> bodyParams,
        List<String> quickReplyPayloads, String headerImageMediaId) {
      this(name, languageCode, headerParams, bodyParams, quickReplyPayloads, headerImageMediaId,
          List.of());
    }

    public TemplateMessage(
        String name, String languageCode, List<String> headerParams, List<String> bodyParams) {
      this(name, languageCode, headerParams, bodyParams, List.of(), null, List.of());
    }

    public TemplateMessage(
        String name, String languageCode, List<String> headerParams, List<String> bodyParams,
        List<String> quickReplyPayloads) {
      this(name, languageCode, headerParams, bodyParams, quickReplyPayloads, null, List.of());
    }
  }

  /** An interactive Flow send. {@code flowId} is the published flow's id; {@code flowToken} is an
   *  opaque correlation token echoed back in the {@code nfm_reply} webhook when the user finishes;
   *  {@code ctaText} labels the button that opens the flow; {@code screen} is the first screen to
   *  render (the flow's entry screen). {@code headerText}/{@code footerText} are optional chrome.
   *  Uses {@code flow_action: "navigate"} — for self-contained (endpoint-less) flows. */
  record FlowMessage(
      String flowId,
      String flowToken,
      String ctaText,
      String headerText,
      String bodyText,
      String footerText,
      String screen) {}

  record AudioMedia(String base64, String mimetype) {}

  record MediaDownload(byte[] bytes, String mimetype) {}
}
