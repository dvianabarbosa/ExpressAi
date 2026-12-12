package com.expressai.application.service;

import com.expressai.application.port.in.ImportConversationHistoryUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WebhookEventPublisher;
import com.expressai.application.service.support.PhoneNumbers;
import com.expressai.application.service.support.WebhookPayloads;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public final class ImportConversationHistoryService implements ImportConversationHistoryUseCase {

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final ProcessedMessageStore processedMessages;
  private final IdGenerator ids;
  private final Clock clock;
  private final WebhookEventPublisher webhookEvents;

  public ImportConversationHistoryService(
      BotRepository bots,
      ConversationRepository conversations,
      ProcessedMessageStore processedMessages,
      IdGenerator ids,
      Clock clock,
      WebhookEventPublisher webhookEvents) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.processedMessages = Objects.requireNonNull(processedMessages, "processedMessages");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.webhookEvents = Objects.requireNonNull(webhookEvents, "webhookEvents");
  }

  @Override
  public Result importHistory(Command command) {
    Optional<Bot> botOpt = bots.findByWhatsappPhoneNumberId(command.phoneNumberId());
    if (botOpt.isEmpty()) {
      return new Result(0, command.messages().size());
    }
    Bot bot = botOpt.get();
    // The owner's "Message yourself" chat must never become a contact. Meta demonstrably mirrors it
    // through smb_message_echoes (see IngestOwnerEchoService); whether it also rides in the history
    // backfill is unverified, so this is a guard rather than a fix for an observed payload. It
    // matters because WabaWebhookController keys history threads on the thread id — the bot's own
    // number for that chat — and its fromBusiness check (from != thread.id) is FALSE there, so the
    // owner's private notes would import as USER messages in a phantom customer thread.
    String ownNumber = PhoneNumbers.digitsOnly(bot.whatsappNumber().orElse(null));

    int imported = 0;
    int skipped = 0;
    // Reuse one Conversation object per counterpart across the batch so multiple history messages
    // for the same customer accumulate before a single save (and preserve chronological order).
    Map<String, Conversation> byCounterpart = new LinkedHashMap<>();

    for (HistoryMessage message : command.messages()) {
      if (message.content() == null || message.content().isBlank()
          || message.waId() == null || message.waId().isBlank()) {
        skipped++;
        continue;
      }
      // Skipped before the dedupe below so a self-chat wamid is never burned in the
      // processed-message store — if a later fix ever wants to consume these, redelivery still
      // carries them.
      if (ownNumber != null && ownNumber.equals(PhoneNumbers.digitsOnly(message.waId()))) {
        skipped++;
        continue;
      }
      // Idempotency: a redelivered history batch must not duplicate rows.
      if (message.wamid() != null && !processedMessages.recordIfAbsent(message.wamid())) {
        skipped++;
        continue;
      }
      Instant timestamp = message.timestamp() == null ? clock.now() : message.timestamp();
      Conversation conversation = byCounterpart.computeIfAbsent(message.waId(), waId -> {
        WhatsappJid jid = WhatsappJid.of(waId + "@s.whatsapp.net");
        return conversations.findByBotIdAndJid(bot.id(), jid)
            .orElseGet(() -> {
              Conversation started =
                  Conversation.start(ConversationId.of(ids.newId()), bot.id(), jid, timestamp);
              webhookEvents.publish(
                  bot.id(), WebhookEventType.CUSTOMER_CREATED, WebhookPayloads.customer(started));
              return started;
            });
      });
      if (message.fromBusiness()) {
        conversation.appendOwnerMessage(MessageId.of(ids.newId()), message.content(), timestamp);
      } else {
        conversation.appendUserMessage(MessageId.of(ids.newId()), message.content(), timestamp);
      }
      imported++;
    }

    byCounterpart.values().forEach(conversations::save);
    return new Result(imported, skipped);
  }
}
