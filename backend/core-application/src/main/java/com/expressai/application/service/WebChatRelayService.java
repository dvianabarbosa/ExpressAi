package com.expressai.application.service;

import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.application.port.in.WebChatRelayUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.WebChatRepository;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.service.support.EmailReplyAlerts;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.WebChatMessage;
import com.expressai.domain.entity.WebChatSession;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.exception.WebChatException;
import com.expressai.domain.exception.WebChatException.Reason;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.WebChatSessionId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

/** Web chat relay (spec 2026-09-25-web-chat-relay-design). Every session is a WEB-channel
 *  conversation, so the visitor shows up in the dashboard as their own thread and the owner can
 *  answer there ({@link #deliverToVisitor}). When the bot also has a linked admin phone, each
 *  visitor message is forwarded into the OWNER_ADMIN thread with the owner-alert branch —
 *  free-form inside the owner's 24h window, one approved template per session outside it, held
 *  otherwise — and the owner's swipe-reply comes back through {@link #relayOwnerReply}. Same claim-before-send
 *  discipline as {@link DeliverOwnerConversationAlertsService}: the post path and the
 *  owner-message flush can both see a HELD row, and only the one that wins the claim sends it. */
@Service
public class WebChatRelayService implements WebChatRelayUseCase {

  private static final Logger log = Logger.getLogger(WebChatRelayService.class.getName());

  public static final String ALERT_TEMPLATE = "owner_web_chat_alert";
  static final int MAX_TEXT = 1_000;
  static final int MAX_CONTEXT = 1_500;
  static final int MAX_NAME = 60;
  static final int MAX_REPLY = 4_000;
  static final int MAX_VISITOR_MESSAGES_PER_SESSION = 40;
  static final int MAX_VISITOR_MESSAGES_PER_BOT_HOUR = 120;
  /** Codes are unique per bot over this span, long past any session's idle limit. */
  static final Duration CODE_UNIQUE_SPAN = Duration.ofDays(7);
  /** No 0/O, 1/I/L: the owner reads these on a phone. */
  private static final String CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
  private static final String APPROVED_STATUS = "APPROVED";

  private final WebChatRepository chats;
  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final OwnerThreadDelivery delivery;
  private final WhatsappTemplateGateway templates;
  private final IdGenerator ids;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  public WebChatRelayService(
      WebChatRepository chats,
      BotRepository bots,
      ConversationRepository conversations,
      OwnerThreadDelivery delivery,
      WhatsappTemplateGateway templates,
      IdGenerator ids,
      Clock clock) {
    this.chats = Objects.requireNonNull(chats, "chats");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.delivery = Objects.requireNonNull(delivery);
    this.templates = Objects.requireNonNull(templates, "templates");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  // ── Public API side ─────────────────────────────────────────────────────────

  @Override
  public OpenedSession open(BotId botId, String visitorName, String context) {
    requireBot(botId);
    Instant now = clock.now();
    String name = clean(visitorName, MAX_NAME);
    String code = freshCode(botId, now);
    WebChatSessionId sessionId = WebChatSessionId.of(ids.newId());
    Conversation thread = Conversation.startWeb(
        ConversationId.of(ids.newId()), botId, WhatsappJid.ofWeb(sessionId.value()), now);
    thread.updateContactName(threadName(code, name), now);
    conversations.save(thread);
    chats.saveSession(new WebChatSession(
        sessionId, botId, code, name, tail(context, MAX_CONTEXT), now, now, null, thread.id()));
    return new OpenedSession(sessionId, code);
  }

  @Override
  public PostedMessage post(BotId botId, WebChatSessionId sessionId, String text) {
    if (text == null || text.isBlank()) {
      throw new IllegalArgumentException("text must not be blank");
    }
    if (text.length() > MAX_TEXT) {
      throw new IllegalArgumentException("text must be at most " + MAX_TEXT + " characters");
    }
    Bot bot = requireBot(botId);
    Instant now = clock.now();
    WebChatSession session = chats.findSession(botId, sessionId)
        .orElseThrow(() -> new WebChatException(Reason.NOT_FOUND, "no such web chat session"));
    if (session.isExpired(now)) {
      throw new WebChatException(Reason.EXPIRED, "web chat session expired");
    }
    Optional<Conversation> ownerThread = ownerThread(bot);
    if (chats.countVisitorMessages(sessionId) >= MAX_VISITOR_MESSAGES_PER_SESSION) {
      throw new WebChatException(Reason.RATE_LIMITED, "too many messages in this session");
    }
    if (chats.countVisitorMessagesSince(botId, now.minus(Duration.ofHours(1)))
        >= MAX_VISITOR_MESSAGES_PER_BOT_HOUR) {
      throw new WebChatException(Reason.RATE_LIMITED, "too many web chat messages this hour");
    }

    String visitorText = text.strip();
    WebChatMessage row = chats.append(
        WebChatMessage.visitor(sessionId, botId, visitorText, now, ownerThread.isPresent()));
    mirror(session, c -> c.appendUserMessage(MessageId.of(ids.newId()), visitorText, now));
    session = session.visitorWrote(now);
    Delivery delivery = Delivery.RECEIVED;
    if (ownerThread.isPresent()) {
      Conversation thread = ownerThread.get();
      delivery = Delivery.QUEUED;
      if (this.delivery.reachable(bot, thread, now)) {
        if (deliver(bot, thread, session, row, now)) {
          delivery = Delivery.SENT;
        }
      } else if (session.alertedAt() == null && templateApproved(bot, thread)) {
        if (sendAlertTemplate(bot, thread, now)) {
          session = session.alerted(now);
        }
      }
    }
    chats.saveSession(session);
    return new PostedMessage(row.seq(), delivery);
  }

  @Override
  public List<WebChatMessage> messagesAfter(
      BotId botId, WebChatSessionId sessionId, long afterSeq) {
    requireBot(botId);
    chats.findSession(botId, sessionId)
        .orElseThrow(() -> new WebChatException(Reason.NOT_FOUND, "no such web chat session"));
    return chats.findAfter(sessionId, Math.max(0, afterSeq));
  }

  // ── Ingest side ─────────────────────────────────────────────────────────────

  @Override
  public boolean relayOwnerReply(Bot bot, String quotedWamid, String text, Instant now) {
    if (quotedWamid == null || quotedWamid.isBlank() || text == null || text.isBlank()) {
      return false;
    }
    try {
      Optional<WebChatMessage> quoted = chats.findByForwardWamid(bot.id(), quotedWamid);
      if (quoted.isEmpty() || quoted.get().direction() != WebChatMessage.Direction.VISITOR) {
        return false;
      }
      Optional<WebChatSession> session = chats.findSession(bot.id(), quoted.get().sessionId());
      if (session.isEmpty()) {
        return false;
      }
      String reply = clip(text);
      chats.append(WebChatMessage.agent(quoted.get().sessionId(), bot.id(), reply, now));
      // Same bubble in the visitor's dashboard thread, marked as a human reply.
      mirror(session.get(),
          c -> c.appendManualAssistantMessage(MessageId.of(ids.newId()), reply, now));
      log.info("[web-chat] owner reply relayed bot=" + bot.id().value()
          + " session=" + quoted.get().sessionId().value());
      return true;
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[web-chat] relay failed bot=" + bot.id().value(), ex);
      return false;
    }
  }

  @Override
  public void flushHeld(Bot bot, Conversation ownerThread, Instant now) {
    try {
      List<WebChatMessage> held = chats.findHeld(bot.id());
      if (held.isEmpty()) {
        return;
      }
      Instant cutoff = now.minus(WebChatSession.IDLE_LIMIT);
      Map<WebChatSessionId, Optional<WebChatSession>> sessions = new HashMap<>();
      for (WebChatMessage row : held) {
        Optional<WebChatSession> session = sessions.computeIfAbsent(
            row.sessionId(), id -> chats.findSession(bot.id(), id));
        if (row.createdAt().isBefore(cutoff) || session.isEmpty()) {
          chats.markExpired(row.seq());
          continue;
        }
        deliver(bot, ownerThread, session.get(), row, now);
      }
      // The template ping is spent: the next closed-window stretch may ping again.
      for (Optional<WebChatSession> s : sessions.values()) {
        if (s.isPresent() && s.get().alertedAt() != null) {
          chats.saveSession(s.get().withoutAlert());
        }
      }
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[web-chat] flush failed bot=" + bot.id().value(), ex);
    }
  }

  // ── Dashboard side ──────────────────────────────────────────────────────────

  @Override
  public void deliverToVisitor(Conversation webConversation, String text, Instant now) {
    if (!webConversation.jid().isWeb()) {
      throw new IllegalArgumentException("not a web chat conversation");
    }
    WebChatSessionId sessionId = WebChatSessionId.of(webConversation.jid().webSessionId());
    chats.findSession(webConversation.botId(), sessionId)
        .orElseThrow(() -> new WebChatException(Reason.NOT_FOUND, "no such web chat session"));
    chats.append(WebChatMessage.agent(sessionId, webConversation.botId(), clip(text), now));
  }

  // ── Delivery ────────────────────────────────────────────────────────────────

  /** Claims the row, appends the forward to the admin thread, sends it, and stores its wamid —
   *  the key the owner's swipe-reply comes back with. Everything after a winning claim is inside
   *  the try: a claimed row is consumed and never retried. */
  private boolean deliver(
      Bot bot, Conversation thread, WebChatSession session, WebChatMessage row, Instant now) {
    if (!chats.claimForSend(row.seq())) {
      return false;
    }
    try {
      boolean first = chats.firstVisitorSeq(session.id()).map(s -> s.equals(row.seq()))
          .orElse(false);
      String text = forwardText(bot, session, row.text(), first, thread.isManager());
      Message persisted = thread.appendAssistantMessage(MessageId.of(ids.newId()), text, now, MessageOrigin.PROACTIVE);
      conversations.saveOwnerPost(thread);
      String wamid = delivery.send(bot, thread, text);
      if (wamid == null) {
        // Delivered but unroutable: a swipe-reply to it cannot find its way back.
        log.warning("[web-chat] forward sent without a wamid bot=" + bot.id().value());
      } else {
        conversations.attachWabaMessageId(persisted.id(), wamid);
      }
      chats.markSent(row.seq(), wamid);
      return true;
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[web-chat] forward failed bot=" + bot.id().value()
          + " seq=" + row.seq(), ex);
      chats.markFailed(row.seq());
      return false;
    }
  }

  private boolean sendAlertTemplate(Bot bot, Conversation thread, Instant now) {
    try {
      String text = thread.isManager() && "va".equalsIgnoreCase(bot.language())
          ? "🌐 T’escriuen des del web. Respon ací per a veure els missatges." : alertText(bot);
      Message persisted = thread.appendAssistantMessage(MessageId.of(ids.newId()), text, now, MessageOrigin.PROACTIVE);
      conversations.saveOwnerPost(thread);
      String wamid = delivery.send(bot, thread, text,
          new TemplateMessage(ALERT_TEMPLATE, templateLanguage(bot), List.of(), List.of()));
      if (wamid != null) {
        conversations.attachWabaMessageId(persisted.id(), wamid);
      }
      return true;
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[web-chat] alert template failed bot=" + bot.id().value(), ex);
      return false;
    }
  }

  static String forwardText(Bot bot, WebChatSession session, String text, boolean withContext) {
    return forwardText(bot, session, text, withContext, false);
  }

  private static String forwardText(Bot bot, WebChatSession session, String text,
      boolean withContext, boolean manager) {
    boolean va = manager && "va".equalsIgnoreCase(bot.language());
    boolean en = EmailReplyAlerts.isEnglish(bot);
    StringBuilder b = new StringBuilder("🌐 Web #").append(session.code());
    if (session.visitorName() != null) {
      b.append(" · ").append(session.visitorName());
    }
    if (withContext && session.context() != null) {
      b.append(en ? "\nEarlier, with the AI assistant:\n" : va ? "\nAbans, amb l’assistent IA:\n" : "\nAntes, con el asistente IA:\n")
          .append(session.context())
          .append("\n—");
    }
    b.append('\n').append(text).append("\n\n")
        .append(en ? "↩️ Swipe-reply to this message to answer"
            : va ? "↩️ Llisca el missatge per a respondre" : "↩️ Desliza este mensaje para responder");
    return b.toString();
  }

  static String alertText(Bot bot) {
    return EmailReplyAlerts.isEnglish(bot)
        ? "🌐 Someone is writing to you from the website. Reply here to see their messages."
        : "🌐 Alguien te escribe desde la web. Responde aquí para ver sus mensajes.";
  }

  // ── Guards and helpers ──────────────────────────────────────────────────────

  private Bot requireBot(BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    if (!bot.hasCapability(Bot.CAPABILITY_INTEGRATIONS)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INTEGRATIONS);
    }
    return bot;
  }

  /** The admin thread of a live link — a WhatsApp number to send from, a verified admin phone,
   *  and an OWNER_ADMIN thread that belongs to that phone — or empty, and then visitor messages
   *  live in the dashboard thread only. Never throws: the phone is optional. */
  private Optional<Conversation> ownerThread(Bot bot) {
    try {
      return delivery.lines().live(bot);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[web-chat] admin thread lookup failed bot=" + bot.id().value(), ex);
      return Optional.empty();
    }
  }

  /** Appends to the session's WEB conversation and saves it. Best effort: the wire log the
   *  widget polls is already written, and a pre-V119 session has no conversation at all. */
  private void mirror(WebChatSession session, Consumer<Conversation> append) {
    if (session.conversationId() == null) {
      return;
    }
    try {
      conversations.findById(session.conversationId()).ifPresent(c -> {
        append.accept(c);
        conversations.save(c);
      });
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[web-chat] dashboard mirror failed session="
          + session.id().value(), ex);
    }
  }

  static String threadName(String code, String visitorName) {
    return visitorName == null ? "Web #" + code : "Web #" + code + " · " + visitorName;
  }

  private static String clip(String text) {
    String s = text.strip();
    return s.length() > MAX_REPLY ? s.substring(0, MAX_REPLY) : s;
  }

  private String freshCode(BotId botId, Instant now) {
    Instant since = now.minus(CODE_UNIQUE_SPAN);
    String code = randomCode();
    for (int i = 0; i < 10 && chats.codeInUseSince(botId, code, since); i++) {
      code = randomCode();
    }
    return code;
  }

  private String randomCode() {
    char[] c = new char[4];
    for (int i = 0; i < c.length; i++) {
      c[i] = CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length()));
    }
    return new String(c);
  }

  private boolean templateApproved(Bot bot, Conversation thread) {
    Optional<String> wabaId = delivery.lines().waba(bot, thread);
    if (wabaId.isEmpty()) {
      return false;
    }
    String language = templateLanguage(bot);
    try {
      return templates.listTemplates(wabaId.get()).stream().anyMatch(t ->
          ALERT_TEMPLATE.equals(t.name())
              && OwnerThreadDelivery.fits(thread, t, 0)
              && language.equals(t.language())
              && APPROVED_STATUS.equals(t.status()));
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[web-chat] template lookup failed bot=" + bot.id().value(), ex);
      return false;
    }
  }

  private static String templateLanguage(Bot bot) {
    return EmailReplyAlerts.isEnglish(bot) ? "en" : "es";
  }

  /** One line, control characters removed, clipped; blank → null. */
  static String clean(String raw, int max) {
    if (raw == null) {
      return null;
    }
    String s = raw.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").strip();
    if (s.isEmpty()) {
      return null;
    }
    return s.length() > max ? s.substring(0, max) : s;
  }

  /** The last {@code max} characters (the end of a transcript is what matters); blank → null. */
  static String tail(String raw, int max) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    String s = raw.strip();
    return s.length() > max ? "…" + s.substring(s.length() - max) : s;
  }
}
