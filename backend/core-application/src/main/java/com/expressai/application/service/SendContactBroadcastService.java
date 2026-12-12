package com.expressai.application.service;

import com.expressai.application.button.ButtonActionPayload;
import com.expressai.application.port.in.RegisterDailyOrderPledgeUseCase;
import com.expressai.application.port.in.SendContactBroadcastUseCase;
import com.expressai.application.port.out.TemplateButtonActionRepository;
import com.expressai.domain.entity.TemplateButtonAction;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyValueFeedGateway;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.MessageId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;

/** Sends the bot's configured daily-reminder template to every one of its contacts, on demand, via
 *  the app's gateway — so each send is persisted in the conversation and gets delivery ticks. This
 *  is the recorded, trackable alternative to an out-of-band Graph API blast.
 *
 *  <p>Reuses the same template-resolution rules as the scheduled daily reminder
 *  ({@link Bot#TEMPLATE_PARAM_CUSTOMER_NAME} → per-customer name, {@link Bot#TEMPLATE_PARAM_FEED} →
 *  today's feed value) and attaches the pledge button payloads when batch pre-order is enabled, so a
 *  recipient who taps records a pledge just like the morning broadcast. */
@Service
public final class SendContactBroadcastService implements SendContactBroadcastUseCase {

  private static final Logger log = System.getLogger(SendContactBroadcastService.class.getName());

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final WhatsappGateway whatsapp;
  private final DailyValueFeedGateway feed;
  private final TemplateButtonActionRepository buttonActions;
  private final TemplateHeaderImageMediaUploader headerImageMedia;
  private final ProcessedMessageStore processedMessages;
  private final IdGenerator ids;
  private final Clock clock;

  public SendContactBroadcastService(
      BotRepository bots,
      ConversationRepository conversations,
      WhatsappGateway whatsapp,
      DailyValueFeedGateway feed,
      TemplateButtonActionRepository buttonActions,
      TemplateHeaderImageMediaUploader headerImageMedia,
      ProcessedMessageStore processedMessages,
      IdGenerator ids,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots);
    this.conversations = Objects.requireNonNull(conversations);
    this.whatsapp = Objects.requireNonNull(whatsapp);
    this.feed = Objects.requireNonNull(feed);
    this.buttonActions = Objects.requireNonNull(buttonActions);
    this.processedMessages = Objects.requireNonNull(processedMessages, "processedMessages");
    this.headerImageMedia = Objects.requireNonNull(headerImageMedia);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public Result run(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    String phoneNumberId = bot.whatsappPhoneNumberId()
        .orElseThrow(() -> new IllegalStateException("Bot has no WhatsApp number connected."));
    String templateName = bot.dailyReminderTemplateName()
        .orElseThrow(() -> new IllegalStateException(
            "No broadcast template is configured for this bot. Bind one in the daily-reminder "
                + "settings first."));
    String language = bot.dailyReminderTemplateLanguage()
        .orElseThrow(() -> new IllegalStateException("Broadcast template has no language set."));

    String feedValue = null;
    if (bot.dailyReminderTemplateParams().contains(Bot.TEMPLATE_PARAM_FEED)) {
      feedValue = feed.fetchTodayValue(bot.dailyReminderFeedUrl().orElse(null))
          .orElseThrow(() -> new IllegalStateException(
              "The template uses {{feed}} but the feed returned no value — cannot broadcast now."));
    }

    // Button payloads come from the template's action bindings when configured; otherwise fall back
    // to the legacy fixed pledge buttons for batch bots, so un-migrated templates are unchanged.
    List<TemplateButtonAction> bindings =
        buttonActions.findByBotIdAndTemplateName(bot.id(), templateName);
    List<String> buttonPayloads = !bindings.isEmpty()
        ? ButtonActionPayload.payloadsFor(bindings)
        : (bot.batchPreorderEnabled()
            ? List.of(RegisterDailyOrderPledgeUseCase.pledgePayload(1),
                RegisterDailyOrderPledgeUseCase.pledgePayload(2))
            : List.of());

    // Image-header templates: upload the stored image once and reuse the media id for every
    // contact. A failed upload fails the whole run before anything is recorded or sent.
    String headerImageMediaId = headerImageMedia
        .uploadFor(bot.id(), phoneNumberId, templateName)
        .orElse(null);

    Instant now = clock.now();
    int total = 0;
    int sent = 0;
    for (Conversation convo : conversations.findByBotId(bot.id())) {
      // Template broadcasts are WhatsApp-only; Instagram forbids business-initiated messages.
      if (convo.channel() != ConversationChannel.WHATSAPP) continue;
      total++;
      if (convo.isBotPaused()) continue;
      if (deliver(bot, convo, phoneNumberId, templateName, language, feedValue, buttonPayloads,
          headerImageMediaId, now)) {
        sent++;
      }
    }
    return new Result(total, sent);
  }

  private boolean deliver(
      Bot bot, Conversation convo, String phoneNumberId, String templateName, String language,
      String feedValue, List<String> buttonPayloads, String headerImageMediaId, Instant now) {
    String customerName = convo.displayPhone().orElseGet(() -> convo.jid().toE164().value());
    List<String> resolved = bot.dailyReminderTemplateParams().stream()
        .map(p -> {
          if (Bot.TEMPLATE_PARAM_CUSTOMER_NAME.equals(p)) return customerName;
          if (Bot.TEMPLATE_PARAM_FEED.equals(p)) return feedValue;
          return p;
        })
        .toList();

    String marker = resolved.isEmpty()
        ? "[" + templateName + "]"
        : "[" + templateName + "] " + String.join(" · ", resolved);
    Message persisted = convo.appendAssistantMessage(
        MessageId.of(ids.newId()), marker, now, com.expressai.domain.enums.MessageOrigin.BULK);
    conversations.save(convo);

    String wamid;
    try {
      wamid = whatsapp.sendTemplate(
          phoneNumberId, convo.jid(),
          new WhatsappGateway.TemplateMessage(templateName, language, List.of(), resolved,
              buttonPayloads, headerImageMediaId));
    } catch (RuntimeException ex) {
      conversations.markMessageFailed(persisted.id(), failureText(ex));
      log.log(Level.WARNING,
          "[broadcast] send failed convo=" + convo.id().value() + ": " + ex);
      return false;
    }
    if (wamid != null) {
      conversations.attachWabaMessageId(persisted.id(), wamid);
      // Register our own sent wamid so a Coexistence echo of this send is recognised as ours and
      // does not pause the bot (IngestOwnerEchoService dedupes on it). Essential here: the row
      // stores a template marker, not the delivered text, so that service's content-match guard
      // can never recognise this send — without the wamid a blast would pause every recipient.
      processedMessages.recordIfAbsent(wamid);
    }
    return true;
  }

  private static String failureText(RuntimeException ex) {
    String msg = ex.getMessage();
    if (msg == null || msg.isBlank()) {
      msg = ex.getClass().getSimpleName();
    }
    return msg.length() > 1000 ? msg.substring(0, 1000) : msg;
  }
}
