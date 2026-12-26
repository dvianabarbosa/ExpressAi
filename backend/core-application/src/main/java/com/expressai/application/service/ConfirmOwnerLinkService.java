package com.expressai.application.service;

import com.expressai.application.port.in.ConfirmOwnerLinkUseCase;
import com.expressai.application.port.out.BotAdminLinkCodeRepository;
import com.expressai.application.port.out.BotAdminLinkCodeRepository.PendingConfirmation;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.service.support.AdminLinkAlerts;
import com.expressai.application.service.support.OwnerPhoneTeardown;
import com.expressai.application.service.support.EmailReplyAlerts;
import com.expressai.application.service.support.LinkTokens;
import com.expressai.application.service.support.OwnerConversationAlerts;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

/**
 * Completes the per-bot admin-link handshake from the emailed token (staged by the ingest path
 * on code match). Confirming binds the number to THAT bot alone, deletes the whole handshake
 * row (code and pending confirmation alike), claims the WhatsApp thread as the bot's admin line,
 * and announces "✅" back on it — best-effort: the link must hold even if the thread is gone or
 * the send fails, because the owner is looking at the confirmation page, not at WhatsApp.
 */
@Service
public class ConfirmOwnerLinkService implements ConfirmOwnerLinkUseCase {

  private static final Logger log = Logger.getLogger(ConfirmOwnerLinkService.class.getName());

  private final BotAdminLinkCodeRepository codes;
  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final WhatsappGateway whatsapp;
  private final IdGenerator ids;
  private final Clock clock;
  private final WhatsappTemplateGateway templates;
  private final AdminLinkAlerts alerts;
  private final OwnerPhoneTeardown teardown;

  public ConfirmOwnerLinkService(
      BotAdminLinkCodeRepository codes,
      BotRepository bots,
      ConversationRepository conversations,
      WhatsappGateway whatsapp,
      IdGenerator ids,
      Clock clock,
      WhatsappTemplateGateway templates,
      AdminLinkAlerts alerts,
      OwnerPhoneTeardown teardown) {
    this.codes = Objects.requireNonNull(codes, "codes");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.whatsapp = Objects.requireNonNull(whatsapp, "whatsapp");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.templates = Objects.requireNonNull(templates, "templates");
    this.alerts = Objects.requireNonNull(alerts, "alerts");
    this.teardown = Objects.requireNonNull(teardown, "teardown");
  }

  @Override
  public Optional<LinkPreview> preview(String token) {
    Instant now = clock.now();
    return codes.findPendingByTokenHash(LinkTokens.sha256Hex(token), now)
        .flatMap(pending -> bots.findById(pending.botId())
            .map(bot -> preview(bot, pending)));
  }

  @Override
  public Optional<LinkPreview> confirm(String token) {
    Instant now = clock.now();
    Optional<PendingConfirmation> pendingOpt =
        codes.findPendingByTokenHash(LinkTokens.sha256Hex(token), now);
    if (pendingOpt.isEmpty()) {
      return Optional.empty();
    }
    PendingConfirmation pending = pendingOpt.get();
    Optional<Bot> botOpt = bots.findById(pending.botId());
    if (botOpt.isEmpty()) {
      return Optional.empty();
    }
    Bot bot = botOpt.get();
    Optional<String> replaced = bot.hasVerifiedAdminPhone()
        ? bot.adminPhone().filter(previous -> !previous.equals(pending.phoneDigits()))
        : Optional.empty();
    // A replaced phone loses everything an unlinked one does. Before the bind, so that a failure
    // leaves the emailed link usable for another try.
    if (replaced.isPresent()) teardown.run(bot, now);
    bot.linkAdminPhone(pending.phoneDigits(), now);
    bots.save(bot);
    codes.delete(bot.id());
    alerts.linked(bot, pending.phoneDigits(), replaced, now);
    announceOnThread(bot, pending, now);
    provisionOwnerTemplates(bot);
    return Optional.of(preview(bot, pending));
  }

  /** Claims the thread the code was texted on as this bot's admin line and posts the welcome
   *  there. Best-effort by design: the confirmation already happened. */
  private void announceOnThread(Bot bot, PendingConfirmation pending, Instant now) {
    try {
      WhatsappJid jid = WhatsappJid.of(pending.phoneDigits() + "@s.whatsapp.net");
      String welcome = linkedWelcome(bot);
      conversations.findByBotIdAndJid(bot.id(), jid).ifPresent(thread -> {
        thread.markOwnerAdmin();
        if (thread.isBotPaused()) {
          thread.resumeBot(now);
        }
        thread.appendAssistantMessage(MessageId.of(ids.newId()), welcome, now);
        conversations.save(thread);
      });
      bot.whatsappPhoneNumberId()
          .ifPresent(phoneNumberId -> whatsapp.sendText(phoneNumberId, jid, welcome));
    } catch (RuntimeException ex) {
      // Swallow: the owner sees the result on the confirmation page either way.
    }
  }

  /** Submit missing templates independently. Neither a lookup nor a creation failure undoes
   *  the link. Outside the service window, each worker waits for its own template's approval.
   *  Matched on name AND language so a bot switching es -> en gets its second template; without
   *  an approved template, digests outside the 24h window are simply held until the owner next
   *  writes (DeliverOwnerConversationAlertsService). */
  private void provisionOwnerTemplates(Bot bot) {
    String wabaId = bot.whatsappBusinessAccountId().orElse(null);
    if (wabaId == null) {
      return;
    }
    String language = EmailReplyAlerts.isEnglish(bot) ? "en" : "es";
    List<WhatsappTemplateGateway.TemplateSummary> existing;
    try {
      existing = templates.listTemplates(wabaId);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[owner-alerts] template lookup failed bot=" + bot.id().value(), ex);
      return;
    }
    provisionIfMissing(bot, existing, wabaId, language, OwnerConversationAlerts.TEMPLATE_NAME,
        OwnerConversationAlerts.templateBody(language), OwnerConversationAlerts.templateExamples());
    provisionIfMissing(bot, existing, wabaId, language,
        OwnerConversationAlerts.REMINDER_TEMPLATE_NAME,
        OwnerConversationAlerts.reminderTemplateBody(language),
        List.of("en".equals(language) ? "call the clinic" : "llamar a la clínica"));
  }

  private void provisionIfMissing(Bot bot, List<WhatsappTemplateGateway.TemplateSummary> existing,
      String wabaId, String language, String name, String body, List<String> examples) {
    try {
      if (existing.stream().anyMatch(t -> name.equals(t.name()) && language.equals(t.language()))) {
        return;
      }
      templates.createTemplate(new WhatsappTemplateGateway.CreateTemplateCommand(
          wabaId, name, language, WhatsappTemplateGateway.TemplateCategory.UTILITY,
          List.of(WhatsappTemplateGateway.Component.body(body, examples))));
    } catch (RuntimeException ex) {
      log.log(Level.WARNING,
          "[owner-alerts] could not provision " + name + " bot=" + bot.id().value(), ex);
    }
  }

  private static LinkPreview preview(Bot bot, PendingConfirmation pending) {
    return new LinkPreview(bot.name(), maskDigits(pending.phoneDigits()));
  }

  private static String linkedWelcome(Bot bot) {
    if (bot.language() != null && bot.language().toLowerCase(java.util.Locale.ROOT)
        .startsWith("en")) {
      return "✅ Number linked. This chat is now your admin line for " + bot.name()
          + ". Ask me about metrics, automations or configuration.";
    }
    return "✅ Número vinculado. Este chat es ahora tu línea de administración de " + bot.name()
        + ". Pregúntame por métricas, automatizaciones o configuración.";
  }

  private static String maskDigits(String digits) {
    int keep = Math.min(3, digits.length());
    return "•".repeat(digits.length() - keep) + digits.substring(digits.length() - keep);
  }
}
