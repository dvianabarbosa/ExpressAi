package com.expressai.application.service;

import com.expressai.application.port.in.DetectEmailRepliesUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.MailReaderGateway;
import com.expressai.application.port.out.OwnerSentEmailRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.service.support.BotEmailSender;
import com.expressai.application.service.support.EmailReplyAlerts;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.OwnerSentEmail;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.id.BotId;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

/** Polls every bot's mailbox for replies to emails the owner admin agent sent, and surfaces
 *  detected replies back to the owner on WhatsApp (spec 2026-09-01-owner-mailbox-reading).
 *
 *  <p>Detection and delivery run as one pass per bot: a bot is visited only while it still has an
 *  unreplied sent email inside {@link #LOOKBACK}. Ruled design decision: once a bot's only sent
 *  emails are all replied, it drops out of
 *  {@link OwnerSentEmailRepository#botIdsWithUnrepliedSince} and this worker will NOT revisit a
 *  reply it previously held (window closed, no approved template) for that bot — that staleness
 *  is bounded and accepted, because delivery of a held alert is guaranteed instead by the
 *  ingest-side flush on the owner's next contact (Task 13), which re-opens the service window and
 *  clears the queue independently of this tick. A per-bot failure (e.g. an IMAP outage) is caught
 *  and logged so it never blocks the others. */
@Service
public class DetectEmailRepliesService implements DetectEmailRepliesUseCase {

  private static final Logger log = Logger.getLogger(DetectEmailRepliesService.class.getName());

  /** Public — Task 12 (a dashboard/tooling consumer) reuses this exact template name. */
  public static final String OWNER_REPLY_ALERT_TEMPLATE = "owner_email_reply_alert";
  static final Duration LOOKBACK = Duration.ofDays(30);
  static final int SINCE_LIMIT = 200;
  private static final String APPROVED_STATUS = "APPROVED";

  private final OwnerSentEmailRepository sentEmails;
  private final BotRepository bots;
  private final IntegrationRepository integrations;
  private final BotEmailSender emailSender;
  private final MailReaderGateway mailReader;
  private final ConversationRepository conversations;
  private final WhatsappGateway whatsapp;
  private final WhatsappTemplateGateway templates;
  private final IdGenerator ids;
  private final Clock clock;

  public DetectEmailRepliesService(
      OwnerSentEmailRepository sentEmails,
      BotRepository bots,
      IntegrationRepository integrations,
      BotEmailSender emailSender,
      MailReaderGateway mailReader,
      ConversationRepository conversations,
      WhatsappGateway whatsapp,
      WhatsappTemplateGateway templates,
      IdGenerator ids,
      Clock clock) {
    this.sentEmails = Objects.requireNonNull(sentEmails, "sentEmails");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.integrations = Objects.requireNonNull(integrations, "integrations");
    this.emailSender = Objects.requireNonNull(emailSender, "emailSender");
    this.mailReader = Objects.requireNonNull(mailReader, "mailReader");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.whatsapp = Objects.requireNonNull(whatsapp, "whatsapp");
    this.templates = Objects.requireNonNull(templates, "templates");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Result run() {
    Instant now = clock.now();
    Instant since = now.minus(LOOKBACK);
    int botsChecked = 0;
    int repliesDetected = 0;
    int alertsSent = 0;
    int alertsHeld = 0;
    int alertsFailed = 0;
    for (BotId botId : sentEmails.botIdsWithUnrepliedSince(since)) {
      try {
        Integration imap = emailSender.imapTransportFor(botId).orElse(null);
        if (imap == null) {
          continue; // IMAP disconnected/disabled since the email was sent — skip silently.
        }
        botsChecked++;

        MailReaderGateway.SinceResult inbound = mailReader.since(
            imap.imapCredentials().orElseThrow(), imap.imapWatermark().orElse(null), SINCE_LIMIT);

        Map<String, OwnerSentEmail> open = new HashMap<>();
        for (OwnerSentEmail e : sentEmails.findUnrepliedByBotSince(botId, since)) {
          open.put(e.messageId(), e);
        }
        for (MailReaderGateway.ReplyHeader h : inbound.headers()) {
          for (String referenced : h.referencedIds()) {
            OwnerSentEmail hit = open.get(referenced);
            if (hit != null && !hit.isReplied()) {
              hit.markReplied(h.from(), h.subject(), h.receivedAt());
              sentEmails.save(hit);
              repliesDetected++;
            }
          }
        }
        // Watermark advances (and the integration is saved) even when nothing matched — a bot
        // with no replies this tick must not be re-scanned from the same position forever.
        imap.advanceImapWatermark(inbound.newWatermark());
        integrations.save(imap);

        Bot bot = bots.findById(botId).orElse(null);
        if (bot == null) {
          continue;
        }
        DeliveryTally tally = deliverAlerts(bot, now);
        alertsSent += tally.sent();
        alertsHeld += tally.held();
        alertsFailed += tally.failed();
      } catch (RuntimeException ex) {
        log.log(Level.WARNING, "[email-replies] bot " + botId.value() + " failed", ex);
      }
    }
    return new Result(botsChecked, repliesDetected, alertsSent, alertsHeld, alertsFailed);
  }

  private record DeliveryTally(int sent, int held, int failed) {}

  /** {@code {0,0,0}} when the bot has no OWNER_ADMIN conversation, rather than counting its due
   *  rows as held: there is no conversation id to query {@code findRepliedUnnotifiedByConversation}
   *  by, so nothing is enumerable here. Unreachable in practice — a row only exists because the
   *  {@code send_email} tool required an OWNER_ADMIN thread to stage the action in the first
   *  place. */
  private DeliveryTally deliverAlerts(Bot bot, Instant now) {
    // An email is alerted on the thread it was sent from: the owner's phone thread, the dashboard
    // thread, or both.
    List<Conversation> threads = new ArrayList<>();
    conversations.findByBotIdAndKind(bot.id(), ConversationKind.OWNER_ADMIN)
        .ifPresent(threads::add);
    conversations.findByBotIdAndJid(bot.id(), WhatsappJid.ofDashboard(bot.id().value()))
        .ifPresent(threads::add);
    int sent = 0;
    int held = 0;
    int failed = 0;
    for (Conversation convo : threads) {
     for (OwnerSentEmail row : sentEmails.findRepliedUnnotifiedByConversation(convo.id())) {
      try {
        switch (deliverOne(bot, convo, row, now)) {
          case SENT -> sent++;
          case HELD -> held++;
          case FAILED -> failed++;
          // Another caller (the ingest-side flush) already claimed this row's tryMarkNotified
          // this tick — it is being delivered there, not here, so nothing is counted for it.
          case ALREADY_CLAIMED -> { }
        }
      } catch (RuntimeException ex) {
        // Unexpected failure BEFORE the row was ever marked notified (e.g. listTemplates itself
        // threw) — the row is still pending, not consumed, so this counts as held, not failed.
        log.log(Level.WARNING, "[email-replies] alert delivery failed bot=" + bot.id().value()
            + " email=" + row.messageId(), ex);
        held++;
      }
     }
    }
    return new DeliveryTally(sent, held, failed);
  }

  /** {@code ALREADY_CLAIMED}: {@link OwnerSentEmailRepository#tryMarkNotified} lost the race —
   *  the worker tick and the ingest-side flush ({@code IngestIncomingWhatsappMessageService
   *  #flushHeldEmailReplyAlerts}) both read {@code findRepliedUnnotifiedByConversation}
   *  independently, so both can observe the same unnotified row. Whichever call's
   *  {@code tryMarkNotified} loses skips the send entirely — it is being delivered by the other
   *  caller, so it counts as neither sent, held, nor failed. */
  private enum DeliveryOutcome { SENT, HELD, FAILED, ALREADY_CLAIMED }

  private DeliveryOutcome deliverOne(Bot bot, Conversation convo, OwnerSentEmail row, Instant now) {
    Optional<String> phoneNumberId = bot.whatsappPhoneNumberId();
    boolean dashboard = OwnerThreadDelivery.isDashboard(convo);
    if (!dashboard && phoneNumberId.isEmpty()) {
      return DeliveryOutcome.HELD; // nowhere to send — still pending
    }
    String replyFrom = EmailReplyAlerts.replyFrom(bot, row);
    String replySubject = EmailReplyAlerts.replySubject(bot, row);
    String text = EmailReplyAlerts.alertText(bot, row);

    if (dashboard || convo.withinServiceWindow(now)) {
      // Claim the row BEFORE the send — mirrors SendOneShotRemindersService's mark-before-send,
      // but atomically: tryMarkNotified's conditional UPDATE is what actually decides which of
      // two concurrent callers (this tick vs. the ingest-side flush) gets to deliver this row.
      // Once it returns true, the row is consumed and must never be retried, even if everything
      // that follows (persisting the assistant message, the WhatsApp call itself) blows up. That
      // is exactly why EVERYTHING from here down — not just the send — lives inside the try that
      // yields FAILED: an exception from conversations.save or appendAssistantMessage is just as
      // much a "consumed, not pending" outcome as a thrown sendText, and must not fall through to
      // deliverAlerts's outer catch, which counts pre-claim failures as HELD (still pending) — a
      // different fact that must not be conflated with this one.
      if (!sentEmails.tryMarkNotified(row.messageId(), now)) {
        return DeliveryOutcome.ALREADY_CLAIMED;
      }
      try {
        Message persisted = convo.appendAssistantMessage(
            MessageId.of(ids.newId()), text, now, MessageOrigin.PROACTIVE);
        conversations.save(convo);
        String wamid = OwnerThreadDelivery.send(whatsapp, bot, convo, text);
        if (wamid != null) {
          conversations.attachWabaMessageId(persisted.id(), wamid);
        }
        return DeliveryOutcome.SENT;
      } catch (RuntimeException ex) {
        log.log(Level.WARNING, "[email-replies] free-form send failed bot=" + bot.id().value()
            + " email=" + row.messageId(), ex);
        return DeliveryOutcome.FAILED;
      }
    }

    if (!templateApproved(bot)) {
      return DeliveryOutcome.HELD; // outside the window and no approved template — still pending
    }
    // Same claim-before-everything-else rule as the free-form branch above.
    if (!sentEmails.tryMarkNotified(row.messageId(), now)) {
      return DeliveryOutcome.ALREADY_CLAIMED;
    }
    try {
      Message persisted = convo.appendAssistantMessage(MessageId.of(ids.newId()), text, now);
      conversations.save(convo);
      String wamid = whatsapp.sendTemplate(
          phoneNumberId.get(),
          convo.jid(),
          new TemplateMessage(
              OWNER_REPLY_ALERT_TEMPLATE, templateLanguage(bot), List.of(),
              List.of(replyFrom, replySubject)));
      if (wamid != null) {
        conversations.attachWabaMessageId(persisted.id(), wamid);
      }
      return DeliveryOutcome.SENT;
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[email-replies] template send failed bot=" + bot.id().value()
          + " email=" + row.messageId(), ex);
      return DeliveryOutcome.FAILED;
    }
  }

  private boolean templateApproved(Bot bot) {
    Optional<String> wabaId = bot.whatsappBusinessAccountId();
    if (wabaId.isEmpty()) {
      return false;
    }
    String language = templateLanguage(bot);
    return templates.listTemplates(wabaId.get()).stream().anyMatch(t ->
        OWNER_REPLY_ALERT_TEMPLATE.equals(t.name())
            && language.equals(t.language())
            && APPROVED_STATUS.equals(t.status()));
  }

  private static String templateLanguage(Bot bot) {
    return EmailReplyAlerts.isEnglish(bot) ? "en" : "es";
  }
}
