package com.expressai.application.port.in;

import com.expressai.domain.valuetype.WhatsappJid;
import java.util.List;
import java.util.Objects;

/** Processes a single inbound WhatsApp message arriving via the Evolution API webhook.
 *  Encapsulates: idempotency, audio transcription, reply-mode filtering, daily-limit
 *  enforcement, conversation persistence, AI dispatch with tool-calls, and the outbound
 *  reply send. */
public interface IngestIncomingWhatsappMessageUseCase {

  IngestResult ingest(IngestCommand command);

  record IngestCommand(
      String phoneNumberId,
      String messageId,
      WhatsappJid remoteJid,
      boolean fromMe,
      String text,
      AudioPayload audio,
      CatalogSelection catalogSelection,
      OrderPayload order,
      ButtonReply buttonReply,
      String businessDisplayPhone,
      String flowResponse,
      MediaPayload media,
      LocationPayload location,
      String unsupportedType,
      String contactName,
      String quotedMessageId,
      java.time.Instant providerTime) {

    public IngestCommand(String phoneNumberId, String messageId, WhatsappJid remoteJid, boolean fromMe,
        String text, AudioPayload audio, CatalogSelection catalogSelection, OrderPayload order,
        ButtonReply buttonReply, String businessDisplayPhone, String flowResponse, MediaPayload media,
        LocationPayload location, String unsupportedType, String contactName, String quotedMessageId) {
      this(phoneNumberId, messageId, remoteJid, fromMe, text, audio, catalogSelection, order,
          buttonReply, businessDisplayPhone, flowResponse, media, location, unsupportedType,
          contactName, quotedMessageId, null);
    }

    /** Back-compat constructor from before {@code quotedMessageId} (the wamid a swipe-reply
     *  quotes, from the webhook's {@code context.id}; text messages only) was added. */
    public IngestCommand(
        String phoneNumberId, String messageId, WhatsappJid remoteJid, boolean fromMe,
        String text, AudioPayload audio, CatalogSelection catalogSelection, OrderPayload order,
        ButtonReply buttonReply, String businessDisplayPhone, String flowResponse,
        MediaPayload media, LocationPayload location, String unsupportedType,
        String contactName) {
      this(phoneNumberId, messageId, remoteJid, fromMe, text, audio, catalogSelection, order,
          buttonReply, businessDisplayPhone, flowResponse, media, location, unsupportedType,
          contactName, null);
    }

    /** Back-compat constructor from before {@code contactName} (the customer's WhatsApp profile
     *  name from the webhook's {@code contacts[]}) was added. */
    public IngestCommand(
        String phoneNumberId, String messageId, WhatsappJid remoteJid, boolean fromMe,
        String text, AudioPayload audio, CatalogSelection catalogSelection, OrderPayload order,
        ButtonReply buttonReply, String businessDisplayPhone, String flowResponse,
        MediaPayload media, LocationPayload location, String unsupportedType) {
      this(phoneNumberId, messageId, remoteJid, fromMe, text, audio, catalogSelection, order,
          buttonReply, businessDisplayPhone, flowResponse, media, location, unsupportedType, null);
    }

    /** Back-compat constructor from before {@code unsupportedType} (the wire type of a message
     *  the platform cannot parse — live locations, stickers, contacts — forwarded so the bot can
     *  answer with a fallback instead of going silent) was added. */
    public IngestCommand(
        String phoneNumberId,
        String messageId,
        WhatsappJid remoteJid,
        boolean fromMe,
        String text,
        AudioPayload audio,
        CatalogSelection catalogSelection,
        OrderPayload order,
        ButtonReply buttonReply,
        String businessDisplayPhone,
        String flowResponse,
        MediaPayload media,
        LocationPayload location) {
      this(phoneNumberId, messageId, remoteJid, fromMe, text, audio, catalogSelection, order,
          buttonReply, businessDisplayPhone, flowResponse, media, location, null, null);
    }

    /** Back-compat constructor from before {@code location} (a shared WhatsApp location, e.g. the
     *  built-in "Send your current location") was added. */
    public IngestCommand(
        String phoneNumberId,
        String messageId,
        WhatsappJid remoteJid,
        boolean fromMe,
        String text,
        AudioPayload audio,
        CatalogSelection catalogSelection,
        OrderPayload order,
        ButtonReply buttonReply,
        String businessDisplayPhone,
        String flowResponse,
        MediaPayload media) {
      this(phoneNumberId, messageId, remoteJid, fromMe, text, audio, catalogSelection, order,
          buttonReply, businessDisplayPhone, flowResponse, media, null, null);
    }

    /** Back-compat constructor from before {@code media} (inbound image/document attachments)
     *  was added. */
    public IngestCommand(
        String phoneNumberId,
        String messageId,
        WhatsappJid remoteJid,
        boolean fromMe,
        String text,
        AudioPayload audio,
        CatalogSelection catalogSelection,
        OrderPayload order,
        ButtonReply buttonReply,
        String businessDisplayPhone,
        String flowResponse) {
      this(phoneNumberId, messageId, remoteJid, fromMe, text, audio, catalogSelection, order,
          buttonReply, businessDisplayPhone, flowResponse, null, null);
    }

    /** Back-compat constructor from before {@code flowResponse} (the JSON a customer submits when
     *  finishing an interactive WhatsApp Flow, delivered as an {@code nfm_reply}) was added. */
    public IngestCommand(
        String phoneNumberId,
        String messageId,
        WhatsappJid remoteJid,
        boolean fromMe,
        String text,
        AudioPayload audio,
        CatalogSelection catalogSelection,
        OrderPayload order,
        ButtonReply buttonReply,
        String businessDisplayPhone) {
      this(phoneNumberId, messageId, remoteJid, fromMe, text, audio, catalogSelection, order,
          buttonReply, businessDisplayPhone, null, null);
    }

    /** Back-compat constructor from before {@code businessDisplayPhone} (the bot's own number,
     *  carried in the webhook metadata) was threaded through. */
    public IngestCommand(
        String phoneNumberId,
        String messageId,
        WhatsappJid remoteJid,
        boolean fromMe,
        String text,
        AudioPayload audio,
        CatalogSelection catalogSelection,
        OrderPayload order,
        ButtonReply buttonReply) {
      this(phoneNumberId, messageId, remoteJid, fromMe, text, audio, catalogSelection, order,
          buttonReply, null, null);
    }

    public IngestCommand(
        String phoneNumberId,
        String messageId,
        WhatsappJid remoteJid,
        boolean fromMe,
        String text,
        AudioPayload audio,
        CatalogSelection catalogSelection) {
      this(phoneNumberId, messageId, remoteJid, fromMe, text, audio, catalogSelection, null, null,
          null, null);
    }

    public IngestCommand(
        String phoneNumberId,
        String messageId,
        WhatsappJid remoteJid,
        boolean fromMe,
        String text,
        AudioPayload audio,
        CatalogSelection catalogSelection,
        OrderPayload order) {
      this(phoneNumberId, messageId, remoteJid, fromMe, text, audio, catalogSelection, order, null);
    }
  }

  /** Native list and button replies map id/title to payload/text.
   *  WABA delivers a template's quick-reply button press
   *  as {@code type: "button"} with a static {@code payload} (set at template-approval time) and
   *  the visible {@code text}. The batch pre-order broadcast uses payloads like {@code PLEDGE_1} /
   *  {@code PLEDGE_2}. */
  record ButtonReply(String payload, String text) {

    public ButtonReply {
      payload = payload == null ? "" : payload.trim();
      text = text == null ? "" : text.trim();
    }
  }

  /** Optional inbound audio descriptor. The {@code mediaId} is the WABA {@code media_id}
   *  supplied in the webhook payload; the gateway resolves it to bytes lazily. */
  record AudioPayload(String mediaId, String mimetype) {}

  /** Optional inbound image/document attachment. {@code caption} is the free text the customer
   *  typed alongside the media (may be blank); {@code filename} is only present for documents. */
  record MediaPayload(
      MediaKind kind, String mediaId, String mimetype, String caption, String filename) {

    public MediaPayload {
      Objects.requireNonNull(kind, "kind");
      Objects.requireNonNull(mediaId, "mediaId");
      caption = caption == null ? "" : caption.trim();
      filename = filename == null ? "" : filename.trim();
    }

    public boolean hasCaption() {
      return !caption.isBlank();
    }
  }

  enum MediaKind { IMAGE, DOCUMENT }

  /** Optional inbound shared location (WhatsApp {@code type: "location"}), e.g. the built-in
   *  "Send your current location". {@code name}/{@code address} are only present when the customer
   *  picked a named place instead of their live GPS position. */
  record LocationPayload(double latitude, double longitude, String name, String address) {

    public LocationPayload {
      name = name == null ? "" : name.trim();
      address = address == null ? "" : address.trim();
    }
  }

  /** Optional inbound catalog product selection. */
  record CatalogSelection(String productRetailerId, String title, String description) {

    public CatalogSelection {
      Objects.requireNonNull(productRetailerId, "productRetailerId");
      if (productRetailerId.isBlank()) {
        throw new IllegalArgumentException("productRetailerId must not be blank");
      }
      title = title == null ? "" : title.trim();
      description = description == null ? "" : description.trim();
    }

    public String displayTitle() {
      return title.isBlank() ? productRetailerId : title;
    }
  }

  /** Cart submitted from the WhatsApp shop. WABA delivers this as {@code type: "order"}.
   *  Each item carries the merchant's SKU (product_retailer_id), unit price and quantity;
   *  the buyer may attach a free-text {@code note}. */
  record OrderPayload(String catalogId, String note, String currency, List<OrderItem> items) {

    public OrderPayload {
      catalogId = catalogId == null ? "" : catalogId.trim();
      note = note == null ? "" : note.trim();
      currency = currency == null ? "" : currency.trim();
      items = items == null ? List.of() : List.copyOf(items);
    }

    public boolean hasItems() {
      return !items.isEmpty();
    }
  }

  record OrderItem(String productRetailerId, int quantity, double unitPrice, String currency) {

    public OrderItem {
      Objects.requireNonNull(productRetailerId, "productRetailerId");
      if (productRetailerId.isBlank()) {
        throw new IllegalArgumentException("productRetailerId must not be blank");
      }
      if (quantity < 1) {
        throw new IllegalArgumentException("quantity must be >= 1");
      }
      currency = currency == null ? "" : currency.trim();
    }

    public double lineTotal() {
      return unitPrice * quantity;
    }
  }

  enum IngestResult {
    REPLIED,
    /** The owner swipe-replied to a web chat forward on the admin thread; the text went to the
     *  website visitor and no agent turn ran (spec 2026-09-25-web-chat-relay-design §4). */
    RELAYED_TO_WEB_CHAT,
    IGNORED_DUPLICATE,
    IGNORED_NO_BOT,
    IGNORED_NO_CONTENT,
    IGNORED_GROUP,
    IGNORED_REPLY_MODE,
    IGNORED_TRANSCRIPTION_FAILED,
    /** Conversation has been paused by an operator (manual takeover). The inbound message
     *  is still recorded so the operator can see what came in, but no AI reply is generated
     *  and no message is sent on WhatsApp. */
    IGNORED_BOT_PAUSED,
    /** @deprecated No longer returned. Superseded by the burst queue
     *  ({@link #DEFERRED_TO_BURST}), which merges an album into one turn instead of suppressing
     *  the later photos. Kept so historical logs and any stored values still resolve. */
    @Deprecated
    IGNORED_MEDIA_BURST,
    DAILY_LIMIT_NOTIFIED,
    DAILY_LIMIT_SILENT,
    /** The account hit its plan's monthly message quota and the crossing message was answered with
     *  a one-off notice; the inbound is recorded but no AI reply is generated. */
    MONTHLY_LIMIT_NOTIFIED,
    /** The account is over its plan's monthly quota; the inbound is recorded silently with no AI
     *  reply and no further notice (the notice already went out when the limit was first crossed). */
    MONTHLY_LIMIT_SILENT,
    /** The account is over its monthly AI spend cap (spec 2026-10-06-spend-cap): no AI reply,
     *  and this conversation got its one notice for the month. */
    SPEND_CAP_NOTIFIED,
    /** Over the spend cap, and this conversation was already told this month: recorded only. */
    SPEND_CAP_SILENT,
    /** The inbound message was recorded and an AI turn was queued for the conversation, to run
     *  once the burst window closes. Not an "ignored" outcome — a reply is coming, it is just not
     *  this call's job to send it. */
    DEFERRED_TO_BURST
  }
}
