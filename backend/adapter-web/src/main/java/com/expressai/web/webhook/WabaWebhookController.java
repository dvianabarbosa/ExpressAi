package com.expressai.web.webhook;

import com.expressai.application.port.in.ManagerMessagesUseCase;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.AudioPayload;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.ButtonReply;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.CatalogSelection;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.IngestCommand;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.LocationPayload;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.MediaKind;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.MediaPayload;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.OrderItem;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.OrderPayload;
import com.expressai.application.port.in.IngestOwnerEchoUseCase;
import com.expressai.application.port.in.ImportConversationHistoryUseCase;
import com.expressai.application.port.in.ImportConversationHistoryUseCase.HistoryMessage;
import com.expressai.application.port.in.RelayInboundWhatsappMessageUseCase;
import com.expressai.application.port.in.SyncPhoneContactsUseCase;
import com.expressai.application.port.in.UpdateMessageDeliveryStatusUseCase;
import java.time.Instant;
import com.expressai.domain.enums.MessageDeliveryStatus;
import com.expressai.domain.valuetype.WhatsappJid;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Receives webhooks from Meta's WhatsApp Business Cloud API. The endpoint serves both the
 *  one-time GET verification handshake (Meta's "Edit Webhook" subscribe step) and the steady-
 *  state POST stream of message events.
 *
 *  <p>POSTs are authenticated via {@code X-Hub-Signature-256}: HMAC-SHA256 of the raw request
 *  body with the Meta App Secret. We verify this in constant time before parsing the payload. */
@RestController
@RequestMapping("/api/webhooks/whatsapp")
public class WabaWebhookController {

  private static final Logger log = LoggerFactory.getLogger(WabaWebhookController.class);
  private static final String HMAC_ALGORITHM = "HmacSHA256";
  private static final String SIGNATURE_PREFIX = "sha256=";

  private final ManagerMessagesUseCase manager;
  private final IngestIncomingWhatsappMessageUseCase ingest;
  private final IngestOwnerEchoUseCase ingestOwnerEcho;
  private final ImportConversationHistoryUseCase importHistory;
  private final UpdateMessageDeliveryStatusUseCase updateDeliveryStatus;
  private final ObjectMapper objectMapper;
  private final String verifyToken;
  private final byte[] appSecret;
  private final SyncPhoneContactsUseCase syncPhoneContacts;
  /** Setter-injected so the many hand-built controller tests keep working without it. */
  private RelayInboundWhatsappMessageUseCase relayInbound;

  public WabaWebhookController(
      IngestIncomingWhatsappMessageUseCase ingest,
      IngestOwnerEchoUseCase ingestOwnerEcho,
      ImportConversationHistoryUseCase importHistory,
      UpdateMessageDeliveryStatusUseCase updateDeliveryStatus,
      ObjectMapper objectMapper,
      @Value("${expressai.whatsapp.waba.verify-token}") String verifyToken,
      @Value("${expressai.whatsapp.waba.app-secret}") String appSecret,
      SyncPhoneContactsUseCase syncPhoneContacts, ManagerMessagesUseCase manager) {
    this.manager = manager;
    this.ingest = ingest;
    this.ingestOwnerEcho = ingestOwnerEcho;
    this.importHistory = importHistory;
    this.updateDeliveryStatus = updateDeliveryStatus;
    this.objectMapper = objectMapper;
    this.verifyToken = verifyToken;
    this.appSecret = appSecret.getBytes(StandardCharsets.UTF_8);
    this.syncPhoneContacts = syncPhoneContacts;
  }

  @Autowired(required = false)
  public void setRelayInbound(RelayInboundWhatsappMessageUseCase relayInbound) {
    this.relayInbound = relayInbound;
  }

  @GetMapping(produces = MediaType.TEXT_PLAIN_VALUE)
  public ResponseEntity<String> verify(
      @RequestParam(value = "hub.mode", required = false) String mode,
      @RequestParam(value = "hub.verify_token", required = false) String token,
      @RequestParam(value = "hub.challenge", required = false) String challenge) {
    if ("subscribe".equals(mode)
        && token != null
        && MessageDigest.isEqual(
            token.getBytes(StandardCharsets.UTF_8),
            verifyToken.getBytes(StandardCharsets.UTF_8))) {
      return ResponseEntity.ok(challenge == null ? "" : challenge);
    }
    return ResponseEntity.status(403).body("");
  }

  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  public Map<String, Boolean> handle(
      @RequestHeader(value = "X-Hub-Signature-256", required = false) String signatureHeader,
      @RequestBody String rawBody,
      HttpServletResponse response) throws IOException {
    if (!verifySignature(signatureHeader, rawBody)) {
      response.setStatus(401);
      return Map.of("ok", false);
    }
    try {
      WebhookEnvelope envelope = objectMapper.readValue(rawBody, WebhookEnvelope.class);
      dispatch(envelope);
    } catch (RuntimeException | IOException e) {
      // Signed requests are acknowledged even when an item needs a local retry.
      log.warn("[WABA Webhook] failed to dispatch payload", e);
    }
    return Map.of("ok", true);
  }

  // ── Dispatch ────────────────────────────────────────────────────────────────

  private void dispatch(WebhookEnvelope envelope) {
    if (envelope == null || envelope.entry == null) return;
    for (Entry entry : envelope.entry) {
      if (entry == null || entry.changes == null) continue;
      for (Change change : entry.changes) {
        if (change == null || change.field == null || change.value == null) continue;
        ChangeValue value = change.value;
        String phoneNumberId = value.metadata == null ? null : value.metadata.phone_number_id;
        String displayPhone = value.metadata == null ? null : value.metadata.display_phone_number;
        boolean reserved = manager.matches(phoneNumberId);
        if (reserved && entry.id != null) route(null, () -> manager.observeWaba(phoneNumberId, entry.id));
        if (reserved && !manager.shared(phoneNumberId) && !"messages".equals(change.field)) continue;
        switch (change.field) {
          case "messages" -> {
            if (value.messages != null) {
              for (IncomingMessage message : value.messages) {
                if (message == null) continue;
                String name = contactName(value.contacts, message.from);
                if (reserved) {
                  var attempted = new java.util.concurrent.atomic.AtomicBoolean();
                  route(message.id, () -> {
                    if (!handleManager(phoneNumberId, message, attempted.getAndSet(true))
                        && manager.shared(phoneNumberId)) {
                      handleSingle(phoneNumberId, displayPhone, message, name);
                    }
                  });
                } else {
                  route(message.id, () -> {
                    Instant at = parseEpochSeconds(message.timestamp);
                    if (manager.privateEvent(phoneNumberId, message.from, message.id, at)) return;
                    if (message.context != null && message.context.id != null
                        && manager.privateEvent(phoneNumberId, message.from, message.context.id, at)) return;
                    handleSingle(phoneNumberId, displayPhone, message, name);
                  });
                }
              }
            }
            // Status events ride on the same 'messages' field. They never arrive at the same time
            // as inbound messages in practice, but Meta's schema permits it — process both branches.
            if (value.statuses != null) {
              for (MessageStatus status : value.statuses) {
                handleStatus(status, reserved ? phoneNumberId : null);
              }
            }
          }
          // Coexistence: the owner sent a message from the WhatsApp Business app on the same number.
          case "smb_message_echoes" ->
              handleOwnerEchoes(phoneNumberId, displayPhone, value.message_echoes);
          // Coexistence: one-time backfill of the number's recent chat history after onboarding.
          case "history" -> handleHistory(phoneNumberId, value.history);
          // Coexistence: the owner's phone address book — full replay after a sync request,
          // then every add/edit/remove (spec 2026-09-09-muted-contacts §5).
          case "smb_app_state_sync" -> handleStateSync(phoneNumberId, value.state_sync);
          default -> { /* ignore unrelated change fields */ }
        }
      }
    }
  }

  /** The profile name Meta sends beside the message for this sender, or null. Matched on
   *  {@code wa_id} — the contacts block lists every sender in the batch. */
  static String contactName(List<Contact> contacts, String from) {
    if (contacts == null || from == null) return null;
    for (Contact c : contacts) {
      if (c != null && from.equals(c.wa_id) && c.profile != null && c.profile.name != null
          && !c.profile.name.isBlank()) {
        return c.profile.name;
      }
    }
    return null;
  }

  /** {@code smb_message_echoes}: each echo is a message the owner typed in the WhatsApp Business
   *  app. Which of two things happens is decided by the recipient ({@code to}).
   *
   *  <p>A customer's chat: the text is recorded as an OWNER message — {@code /bot} included, it is
   *  an ordinary message there — and the bot is paused for that thread, because a reply typed on
   *  the owner's phone is a human takeover (unless the echo is one of our own sends bouncing back,
   *  or the thread was just created by this very echo).
   *
   *  <p>The owner's own number — their "Message yourself" chat, mirrored here by Meta exactly like
   *  a customer chat: the text is read as a command and NEVER stored, so the self-chat can never
   *  become a phantom contact. {@code /bot} resumes every paused thread, {@code /bot <number>} just
   *  one; anything else is discarded so the chat stays usable as a notepad.
   *
   *  <p>{@code displayPhone} is the webhook's {@code metadata.display_phone_number}, threaded
   *  through so the use case can auto-learn the bot's own number — without it, a freshly onboarded
   *  coexistence bot cannot tell the self-chat apart from a customer chat. */
  private void handleOwnerEchoes(
      String phoneNumberId, String displayPhone, List<EchoMessage> echoes) {
    if (phoneNumberId == null || echoes == null) return;
    for (EchoMessage echo : echoes) {
      if (echo == null) continue;
      route(echo.id, () -> {
        boolean self = manager.selfChat(phoneNumberId, echo.to);
        if (!self && manager.privateEvent(phoneNumberId, echo.to, echo.id, parseEpochSeconds(echo.timestamp))) {
          return;
        }
        String content = echo.text == null ? null : echo.text.body;
        try {
          IngestOwnerEchoUseCase.Result result = ingestOwnerEcho.ingest(
              new IngestOwnerEchoUseCase.Command(
                  phoneNumberId, displayPhone, echo.id, echo.to, content, self));
          // The self-chat commands send no confirmation to WhatsApp (anything we send there reaches
          // the customer), so this log is the only trace of them. Everything else stays quiet — normal
          // echo traffic is high volume.
          if (result == null) return;
          switch (result) {
            case RESUMED -> log.info(
                "[WABA Webhook] owner-echo /bot resumed the bot phone={} to={}",
                phoneNumberId, echo.to);
            case IGNORED_NO_CONVERSATION -> log.info(
                "[WABA Webhook] owner-echo command ignored — no conversation phone={} to={}",
                phoneNumberId, echo.to);
            case CONTEXT_RESET -> log.info(
                "[WABA Webhook] owner-echo /reset cleared a thread's AI context phone={} to={}",
                phoneNumberId, echo.to);
            // Consumed by the self-chat control channel and deliberately not stored. Normal traffic,
            // hence INFO — but it MUST leave a trace: if the bot's own number were ever wrong and
            // happened to match a real customer, every owner reply in that customer's chat would be
            // dropped, the bot would keep answering over the human, and this line is the only place
            // that would show it. `to` is not logged: it is the bot's own number by definition.
            case IGNORED_SELF_CHAT -> log.info(
                "[WABA Webhook] owner-echo consumed in the owner's self-chat (not stored) phone={}",
                phoneNumberId);
            default -> { /* recorded/duplicate/no-bot: normal traffic, not logged */ }
          }
        } catch (RuntimeException e) {
          log.warn("[WABA Webhook] owner-echo ingest failed for {}", echo.id, e);
        }
      });
    }
  }

  /** {@code history}: flatten Meta's history → threads → messages into normalized rows and hand
   *  them to the import use case. A message whose {@code from} is the thread's counterpart is an
   *  inbound (USER); anything else was sent by the business/owner (OWNER). */
  private void handleHistory(String phoneNumberId, List<HistoryItem> history) {
    if (phoneNumberId == null || history == null) return;
    List<HistoryMessage> flat = new ArrayList<>();
    for (HistoryItem item : history) {
      if (item == null || item.threads == null) continue;
      for (HistoryThread thread : item.threads) {
        if (thread == null || thread.id == null || thread.messages == null) continue;
        for (HistoryMsg m : thread.messages) {
          if (m == null) continue;
          String content = m.text == null ? null : m.text.body;
          boolean fromBusiness = m.from != null && !m.from.equals(thread.id);
          Instant at = parseEpochSeconds(m.timestamp);
          var row = new HistoryMessage(thread.id, m.id, fromBusiness, content, at);
          String phone = thread.id;
          try {
            if (!manager.privateEvent(phoneNumberId, phone, m.id, at)) flat.add(row);
          } catch (RuntimeException failure) {
            retryLater(m.id, failure, () -> {
              if (!manager.privateEvent(phoneNumberId, phone, m.id, at)) {
                importRows(phoneNumberId, List.of(row));
              }
            });
          }
        }
      }
    }
    importRows(phoneNumberId, flat);
  }

  private void importRows(String phoneNumberId, List<HistoryMessage> flat) {
    if (flat.isEmpty()) return;
    try {
      ImportConversationHistoryUseCase.Result result =
          importHistory.importHistory(new ImportConversationHistoryUseCase.Command(phoneNumberId, flat));
      log.info("[WABA Webhook] history import phone={} imported={} skipped={}",
          phoneNumberId, result.imported(), result.skipped());
    } catch (RuntimeException e) {
      log.warn("[WABA Webhook] history import failed for phone {}", phoneNumberId, e);
    }
  }

  private void handleStateSync(String phoneNumberId, List<StateSyncEntry> entries) {
    if (phoneNumberId == null || entries == null) return;
    List<SyncPhoneContactsUseCase.ContactChange> changes = new ArrayList<>();
    for (StateSyncEntry entry : entries) {
      if (entry == null || entry.contact == null || entry.contact.phone_number == null) continue;
      if (entry.type != null && !"contact".equals(entry.type)) continue;
      SyncPhoneContactsUseCase.Action action =
          "remove".equalsIgnoreCase(entry.action) ? SyncPhoneContactsUseCase.Action.REMOVE
              : SyncPhoneContactsUseCase.Action.ADD;
      changes.add(new SyncPhoneContactsUseCase.ContactChange(
          entry.contact.phone_number, entry.contact.full_name, entry.contact.first_name, action));
    }
    if (changes.isEmpty()) return;
    try {
      SyncPhoneContactsUseCase.Result result =
          syncPhoneContacts.apply(new SyncPhoneContactsUseCase.Command(phoneNumberId, changes));
      log.info("[WABA Webhook] smb_app_state_sync phone={} applied={} skipped={}",
          phoneNumberId, result.applied(), result.skipped());
    } catch (RuntimeException e) {
      log.warn("[WABA Webhook] smb_app_state_sync failed for phone {}", phoneNumberId, e);
    }
  }

  /** Meta sends Unix seconds as a string. Returns null when absent/unparseable so the import use
   *  case falls back to the current time. */
  private static Instant parseEpochSeconds(String raw) {
    if (raw == null || raw.isBlank()) return null;
    try {
      return Instant.ofEpochSecond(Long.parseLong(raw.trim()));
    } catch (NumberFormatException | java.time.DateTimeException e) {
      return null;
    }
  }

  private void handleStatus(MessageStatus event, String managerNumber) {
    if (event == null || event.id == null || event.id.isBlank() || event.status == null) {
      return;
    }
    MessageDeliveryStatus mapped = mapStatus(event.status);
    if (mapped == null) {
      return;
    }
    String failureReason =
        mapped == MessageDeliveryStatus.FAILED ? failureReasonFrom(event.errors) : null;
    if (mapped == MessageDeliveryStatus.FAILED) {
      // Logged before the store update: public-API template sends have no conversation message,
      // so the update matches nothing and this line is the only place Meta's reason survives.
      if (managerNumber != null) {
        log.warn("[manager] delivery failed id={} reason={}", event.id,
            com.expressai.application.log.LogText.bounded(failureReason));
        route(event.id, () -> manager.deliveryFailed(managerNumber, event.id, failureReason));
      } else {
        log.warn("[WABA Webhook] delivery failed id={} reason={}", event.id,
            failureReason != null ? failureReason : "unknown");
      }
    }
    try {
      updateDeliveryStatus.update(
          new UpdateMessageDeliveryStatusUseCase.Command(event.id, mapped, failureReason));
    } catch (RuntimeException e) {
      log.warn("[WABA Webhook] status update failed for {}", event.id, e);
    }
  }

  /** Builds a human-readable failure reason from Meta's status {@code errors}, e.g.
   *  "131047: Re-engagement message — Message failed to send because more than 24 hours have
   *  passed…". Returns null when no error detail is present. */
  private static String failureReasonFrom(List<StatusError> errors) {
    if (errors == null || errors.isEmpty()) {
      return null;
    }
    StatusError e = errors.get(0);
    String detail = e.error_data != null ? e.error_data.details : null;
    String text = detail != null && !detail.isBlank() ? detail
        : (e.message != null && !e.message.isBlank() ? e.message : e.title);
    if (text == null || text.isBlank()) {
      return e.code != null ? String.valueOf(e.code) : null;
    }
    return e.code != null ? e.code + ": " + text : text;
  }

  private static MessageDeliveryStatus mapStatus(String status) {
    // Meta sends lowercase enum names. "sent" is a no-op upgrade for us (we already store SENT
    // when the API call succeeds), but we accept it for completeness.
    return switch (status.toLowerCase(java.util.Locale.ROOT)) {
      case "sent" -> MessageDeliveryStatus.SENT;
      case "delivered" -> MessageDeliveryStatus.DELIVERED;
      case "read" -> MessageDeliveryStatus.READ;
      case "failed" -> MessageDeliveryStatus.FAILED;
      default -> null;
    };
  }

  private void handleSingle(
      String phoneNumberId, String displayPhone, IncomingMessage message, String contactName) {
    if (phoneNumberId == null || message == null || message.from == null) return;
    relayMessageReceived(phoneNumberId, message);
    WhatsappJid jid = WhatsappJid.of(message.from + "@s.whatsapp.net");
    String text = null;
    AudioPayload audio = null;
    CatalogSelection catalogSelection = null;
    OrderPayload order = null;
    ButtonReply buttonReply = null;
    String flowResponse = null;
    MediaPayload media = null;
    LocationPayload location = null;
    String quotedMessageId = null;
    if ("text".equals(message.type) && message.text != null) {
      text = message.text.body;
      // A swipe-reply carries the quoted message's wamid. Text only: the web chat relay routes
      // the owner's typed answer by it (spec 2026-09-25-web-chat-relay-design §4).
      quotedMessageId = message.context == null ? null : message.context.id;
    } else if ("audio".equals(message.type) && message.audio != null) {
      audio = new AudioPayload(message.audio.id, message.audio.mime_type);
    } else if ("image".equals(message.type) && message.image != null && message.image.id != null) {
      media = new MediaPayload(
          MediaKind.IMAGE, message.image.id, message.image.mime_type, message.image.caption, null);
    } else if ("document".equals(message.type)
        && message.document != null && message.document.id != null) {
      media = new MediaPayload(
          MediaKind.DOCUMENT, message.document.id, message.document.mime_type,
          message.document.caption, message.document.filename);
    } else if ("interactive".equals(message.type) && message.interactive != null) {
      catalogSelection = toCatalogSelection(message.interactive);
      flowResponse = toFlowResponse(message.interactive);
      if (message.interactive.button_reply != null) {
        buttonReply = new ButtonReply(
            message.interactive.button_reply.id, message.interactive.button_reply.title);
      } else if (message.interactive.list_reply != null) {
        // Native interactive-list pick: surface the row id + title through the same channel as a
        // quick-reply button tap so the application layer dispatches by payload.
        buttonReply = new ButtonReply(
            message.interactive.list_reply.id, message.interactive.list_reply.title);
      }
    } else if ("order".equals(message.type) && message.order != null) {
      order = toOrderPayload(message.order);
    } else if ("button".equals(message.type) && message.button != null) {
      // Template quick-reply button tap: carries the static payload set at template-approval time
      // (e.g. PLEDGE_1) plus the visible button text.
      buttonReply = new ButtonReply(message.button.payload, message.button.text);
    } else if ("location".equals(message.type)
        && message.location != null
        && message.location.latitude != null
        && message.location.longitude != null) {
      location = new LocationPayload(
          message.location.latitude, message.location.longitude,
          message.location.name, message.location.address);
    }
    String unsupportedType = null;
    if (text == null && audio == null && catalogSelection == null && order == null
        && buttonReply == null && flowResponse == null && media == null && location == null) {
      log.info(
          "[WABA Webhook] unsupported message type '{}' (id={})", message.type, message.id);
      // Reactions and system events are non-substantive — answering them would be noise. Every
      // other unreadable type (live locations arrive as 'unsupported', stickers, contacts,
      // video…) is forwarded so the bot can reply with a fallback instead of going silent.
      if (message.type == null || "reaction".equals(message.type)
          || "system".equals(message.type) || "ephemeral".equals(message.type)) {
        return;
      }
      unsupportedType = message.type;
    }
    try {
      ingest.ingest(new IngestCommand(
          phoneNumberId, message.id, jid, false, text, audio, catalogSelection, order, buttonReply,
          displayPhone, flowResponse, media, location, unsupportedType, contactName,
          quotedMessageId, parseEpochSeconds(message.timestamp)));
    } catch (RuntimeException e) {
      log.warn("[WABA Webhook] ingest failed for {}", message.id, e);
    }
  }

  /** Opt-in {@code message.received} webhook: text and template quick-reply taps only. Runs ahead
   *  of ingest so it fires even when the bot would not answer (spec 2026-10-18). */
  private void relayMessageReceived(String phoneNumberId, IncomingMessage message) {
    if (relayInbound == null) return;
    String text;
    String buttonPayload = null;
    if ("text".equals(message.type) && message.text != null) {
      text = message.text.body;
    } else if ("button".equals(message.type) && message.button != null) {
      text = message.button.text;
      buttonPayload = message.button.payload;
    } else {
      return;
    }
    try {
      relayInbound.relay(new RelayInboundWhatsappMessageUseCase.Command(
          phoneNumberId, message.id, message.from, text, buttonPayload,
          message.context == null ? null : message.context.id,
          parseEpochSeconds(message.timestamp)));
    } catch (RuntimeException e) {
      log.warn("[WABA Webhook] message.received relay failed for {}", message.id, e);
    }
  }

  private OrderPayload toOrderPayload(OrderBody order) {
    if (order == null) {
      return null;
    }
    List<OrderItem> items = new ArrayList<>();
    String inferredCurrency = null;
    if (order.product_items != null) {
      for (ProductItem raw : order.product_items) {
        if (raw == null || raw.product_retailer_id == null || raw.product_retailer_id.isBlank()) {
          continue;
        }
        int quantity = parsePositiveInt(raw.quantity, 1);
        double unitPrice = parseDouble(raw.item_price, 0d);
        String currency = raw.currency == null ? "" : raw.currency.trim();
        if (inferredCurrency == null && !currency.isEmpty()) {
          inferredCurrency = currency;
        }
        items.add(new OrderItem(raw.product_retailer_id.trim(), quantity, unitPrice, currency));
      }
    }
    if (items.isEmpty()) {
      return null;
    }
    return new OrderPayload(order.catalog_id, order.text, inferredCurrency, items);
  }

  private static int parsePositiveInt(Object value, int fallback) {
    if (value == null) return fallback;
    try {
      int parsed = (value instanceof Number n) ? n.intValue() : Integer.parseInt(value.toString().trim());
      return parsed > 0 ? parsed : fallback;
    } catch (NumberFormatException e) {
      return fallback;
    }
  }

  private static double parseDouble(Object value, double fallback) {
    if (value == null) return fallback;
    try {
      return (value instanceof Number n) ? n.doubleValue() : Double.parseDouble(value.toString().trim());
    } catch (NumberFormatException e) {
      return fallback;
    }
  }

  private CatalogSelection toCatalogSelection(InteractiveBody interactive) {
    if (interactive == null) {
      return null;
    }
    if (interactive.product_list_reply != null) {
      return new CatalogSelection(
          firstNonBlank(interactive.product_list_reply.id, interactive.product_list_reply.product_retailer_id),
          interactive.product_list_reply.title,
          interactive.product_list_reply.description);
    }
    if (interactive.product_reply != null) {
      return new CatalogSelection(
          firstNonBlank(interactive.product_reply.id, interactive.product_reply.product_retailer_id),
          interactive.product_reply.title,
          interactive.product_reply.description);
    }
    return null;
  }

  /** Maps a finished WhatsApp Flow ({@code nfm_reply}) to a human-readable answer summary that the
   *  application layer can trace and email. Returns {@code null} when the interactive payload is not
   *  a flow completion. */
  private String toFlowResponse(InteractiveBody interactive) {
    if (interactive == null
        || interactive.nfm_reply == null
        || interactive.nfm_reply.response_json == null
        || interactive.nfm_reply.response_json.isBlank()) {
      return null;
    }
    return formatFlowResponse(interactive.nfm_reply.response_json);
  }

  /** Renders the flow's {@code response_json} (keys → selected ids) as {@code Label: value} lines,
   *  dropping the internal {@code flow_token}. Falls back to the raw JSON on any parse surprise so
   *  no answer is ever silently lost. */
  private String formatFlowResponse(String responseJson) {
    try {
      Map<String, Object> answers =
          objectMapper.readValue(responseJson, new TypeReference<Map<String, Object>>() {});
      StringBuilder out = new StringBuilder();
      for (Map.Entry<String, Object> answer : answers.entrySet()) {
        if ("flow_token".equals(answer.getKey())) {
          continue;
        }
        out.append(prettyKey(answer.getKey()))
            .append(": ")
            .append(prettyValue(answer.getValue()))
            .append('\n');
      }
      String rendered = out.toString().trim();
      return rendered.isEmpty() ? responseJson : rendered;
    } catch (IOException | RuntimeException e) {
      return responseJson;
    }
  }

  private static String prettyKey(String key) {
    String label = key.startsWith("screen_") ? key.substring("screen_".length()) : key;
    label = label.replace('_', ' ').trim();
    if (label.isEmpty()) {
      return key;
    }
    return Character.toUpperCase(label.charAt(0)) + label.substring(1);
  }

  private static String prettyValue(Object value) {
    if (value instanceof List<?> list) {
      List<String> parts = new ArrayList<>();
      for (Object item : list) {
        parts.add(prettyScalar(String.valueOf(item)));
      }
      return String.join(", ", parts);
    }
    return prettyScalar(String.valueOf(value));
  }

  private static String prettyScalar(String value) {
    return value == null ? "" : value.replace('_', ' ');
  }

  private static String firstNonBlank(String first, String second) {
    if (first != null && !first.isBlank()) {
      return first;
    }
    if (second != null && !second.isBlank()) {
      return second;
    }
    return null;
  }

  // ── Signature verification ──────────────────────────────────────────────────

  private boolean verifySignature(String signatureHeader, String rawBody) {
    if (signatureHeader == null || !signatureHeader.startsWith(SIGNATURE_PREFIX)) {
      return false;
    }
    String hex = signatureHeader.substring(SIGNATURE_PREFIX.length());
    byte[] expected;
    try {
      expected = HexFormat.of().parseHex(hex);
    } catch (IllegalArgumentException e) {
      return false;
    }
    byte[] actual = hmacSha256(rawBody.getBytes(StandardCharsets.UTF_8));
    return MessageDigest.isEqual(expected, actual);
  }

  private byte[] hmacSha256(byte[] body) {
    try {
      Mac mac = Mac.getInstance(HMAC_ALGORITHM);
      mac.init(new SecretKeySpec(appSecret, HMAC_ALGORITHM));
      return mac.doFinal(body);
    } catch (java.security.GeneralSecurityException e) {
      throw new IllegalStateException("HMAC init failed", e);
    }
  }

  // ── Wire-format records (mutable POJOs, ignore unknown fields) ──────────────

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class WebhookEnvelope {
    public String object;
    public List<Entry> entry;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class Entry {
    public String id;
    public List<Change> changes;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class Change {
    public String field;
    public ChangeValue value;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class ChangeValue {
    public Metadata metadata;
    public List<Contact> contacts;
    public List<IncomingMessage> messages;
    public List<MessageStatus> statuses;
    /** Coexistence {@code smb_message_echoes}: messages the owner sent from the Business app. */
    public List<EchoMessage> message_echoes;
    /** Coexistence {@code history}: one-time backfill chunks of past chats. */
    public List<HistoryItem> history;
    /** Coexistence {@code smb_app_state_sync}: the phone's contacts (add = new or edited). */
    public List<StateSyncEntry> state_sync;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class EchoMessage {
    public String id;
    public String from;
    public String to;
    public String timestamp;
    public String type;
    public TextBody text;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class HistoryItem {
    public List<HistoryThread> threads;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class HistoryThread {
    /** The counterpart's wa_id (the customer). */
    public String id;
    public List<HistoryMsg> messages;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class HistoryMsg {
    public String id;
    public String from;
    public String to;
    public String timestamp;
    public String type;
    public TextBody text;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class StateSyncEntry {
    public String type;
    public StateSyncContact contact;
    public String action;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class StateSyncContact {
    public String full_name;
    public String first_name;
    public String phone_number;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class MessageStatus {
    /** wamid the status refers to — correlates back to the wamid returned by the send call. */
    public String id;
    /** One of: sent, delivered, read, failed. */
    public String status;
    /** Unix seconds, ignored — we use server time for our own audit. */
    public String timestamp;
    public String recipient_id;
    /** Present on {@code failed} statuses — describes why Meta rejected the message. */
    public List<StatusError> errors;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class StatusError {
    public Integer code;
    public String title;
    public String message;
    public StatusErrorData error_data;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class StatusErrorData {
    public String details;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class Metadata {
    public String phone_number_id;
    public String display_phone_number;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class Contact {
    public String wa_id;
    public ContactProfile profile;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class ContactProfile {
    public String name;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class IncomingMessage {
    public String group_id;
    public boolean from_me;
    public boolean fromMe;
    public String id;
    public String from;
    /** Unix seconds as a string. */
    public String timestamp;
    public String type;
    public TextBody text;
    public AudioBody audio;
    public ImageBody image;
    public DocumentBody document;
    public InteractiveBody interactive;
    public OrderBody order;
    public ButtonBody button;
    public LocationBody location;
    /** Present when the sender swipe-replied to one of our messages. */
    public MessageContext context;
  }

  /** {@code context} of an inbound message: {@code id} is the wamid of the quoted message. */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class MessageContext {
    public String id;
    public String from;
  }

  /** Sent when a customer shares a location (the built-in "Send your current location" or a pinned
   *  place). {@code name}/{@code address} are only present for named places, not live GPS shares. */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class LocationBody {
    public Double latitude;
    public Double longitude;
    public String name;
    public String address;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class ButtonBody {
    public String payload;
    public String text;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class TextBody {
    public String body;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class AudioBody {
    public String id;
    public String mime_type;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class ImageBody {
    public String id;
    public String mime_type;
    public String caption;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class DocumentBody {
    public String id;
    public String mime_type;
    public String caption;
    public String filename;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class InteractiveBody {
    public String type;
    public ProductListReply product_list_reply;
    public ProductReply product_reply;
    /** Sent when a customer finishes an interactive Flow. */
    public NfmReply nfm_reply;
    /** Sent when a customer picks a row from a native interactive list. */
    public ListReply list_reply;
    public ListReply button_reply;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class ListReply {
    public String id;
    public String title;
    public String description;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class NfmReply {
    public String name;
    public String body;
    /** JSON object (as a string) of the answers the customer submitted in the flow. */
    public String response_json;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class ProductListReply {
    public String id;
    public String product_retailer_id;
    public String title;
    public String description;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class ProductReply {
    public String id;
    public String product_retailer_id;
    public String title;
    public String description;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class OrderBody {
    public String catalog_id;
    public String text;
    public List<ProductItem> product_items;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static final class ProductItem {
    public String product_retailer_id;
    public Object quantity;
    public Object item_price;
    public String currency;
  }

  /** @return false when the assistant sharing the number must handle the message. */
  private boolean handleManager(String phoneNumberId, IncomingMessage message, boolean retry) {
    if (message == null) return true;
    if (message.group_id != null || message.from_me || message.fromMe) return true;
    // A thumbs-up is not a question: answering "I couldn't read that" would be noise.
    if ("reaction".equals(message.type)) {
      return !manager.shared(phoneNumberId) || manager.privateEvent(phoneNumberId, message.from,
          message.id, parseEpochSeconds(message.timestamp));
    }
    String action = null;
    if ("interactive".equals(message.type) && message.interactive != null) {
      ListReply row = message.interactive.list_reply != null
          ? message.interactive.list_reply : message.interactive.button_reply;
      if (row == null || row.id == null) {
        return !manager.shared(phoneNumberId) || manager.privateEvent(phoneNumberId, message.from,
          message.id, parseEpochSeconds(message.timestamp));
      }
      action = row.id;
    } else if ("button".equals(message.type) && message.button != null) {
      action = message.button.payload;
    }
    String text = "text".equals(message.type) && message.text != null ? message.text.body : null;
    AudioPayload voice = "audio".equals(message.type) && message.audio != null
        ? new AudioPayload(message.audio.id, message.audio.mime_type) : null;
    MediaPayload media = null;
    if ("image".equals(message.type) && message.image != null && message.image.id != null) {
      media = new MediaPayload(MediaKind.IMAGE, message.image.id, message.image.mime_type,
          message.image.caption, null);
    } else if ("document".equals(message.type) && message.document != null && message.document.id != null) {
      media = new MediaPayload(MediaKind.DOCUMENT, message.document.id, message.document.mime_type,
          message.document.caption, message.document.filename);
    }
    return manager.receive(phoneNumberId, new ManagerMessagesUseCase.Incoming(message.id, message.from, text,
        voice, action, text != null && message.context != null ? message.context.id : null,
        parseEpochSeconds(message.timestamp), retry, media));
  }

  // The signed envelope is acknowledged even on a transient lookup failure. Retry only the
  // affected item, always through the same gate. Never replay successful siblings. Bounded: an item
  // that can never succeed must not repeat its side effects, or fill the memory, for ever.
  private static final int RETRY_ATTEMPTS = 5;
  private static final int RETRY_QUEUE = 1000;
  private record Retry(String id, Runnable item, int left) {}
  private final java.util.Queue<Retry> retries = new java.util.concurrent.ConcurrentLinkedQueue<>();

  private void route(String id, Runnable item) {
    route(new Retry(id, item, RETRY_ATTEMPTS));
  }

  private void route(Retry retry) {
    try {
      retry.item().run();
    } catch (RuntimeException failure) {
      retryLater(retry, failure);
    }
  }

  private void retryLater(String id, RuntimeException failure, Runnable item) {
    retryLater(new Retry(id, item, RETRY_ATTEMPTS), failure);
  }

  private void retryLater(Retry retry, RuntimeException failure) {
    boolean again = retry.left() > 0 && retries.size() < RETRY_QUEUE;
    // The cause only: a database message can quote the phone.
    log.warn("[manager] message failed id={} retry={} cause={}", retry.id(), again,
        failure.getClass().getSimpleName());
    if (again) retries.add(new Retry(retry.id(), retry.item(), retry.left() - 1));
  }

  @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 30000)
  public void retryRouting() {
    for (int i = Math.min(100, retries.size()); i > 0; i--) {
      Retry retry = retries.poll();
      if (retry != null) route(retry);
    }
  }
}
