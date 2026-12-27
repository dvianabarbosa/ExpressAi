package com.expressai.application.service;

import com.expressai.application.log.PhoneMask;
import com.expressai.application.service.support.PhoneNumbers;
import com.expressai.application.port.in.RelayInboundWhatsappMessageUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WebhookEventPublisher;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.WebhookEventType;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Publishes {@code message.received} for inbound WhatsApp text and quick-reply taps. Runs ahead
 * of the AI pipeline so the event fires whether or not the bot would answer; opt-in comes from
 * the endpoint subscription (the outbox is a no-op without one). Never throws.
 */
@Service
public final class RelayInboundMessageService implements RelayInboundWhatsappMessageUseCase {

  private static final System.Logger log = System.getLogger(RelayInboundMessageService.class.getName());

  private final BotRepository bots;
  private final ProcessedMessageStore processed;
  private final WebhookEventPublisher webhooks;
  private final Clock clock;

  public RelayInboundMessageService(
      BotRepository bots, ProcessedMessageStore processed, WebhookEventPublisher webhooks,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.processed = Objects.requireNonNull(processed, "processed");
    this.webhooks = Objects.requireNonNull(webhooks, "webhooks");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public void relay(Command command) {
    try {
      if (command.phoneNumberId() == null || command.messageId() == null
          || command.from() == null || command.from().isBlank()) {
        return;
      }
      // A separate key from the ingest path's own dedup, which records the raw wamid.
      if (!processed.recordIfAbsent("relay:" + command.messageId())) {
        return;
      }
      Optional<Bot> bot = bots.findByWhatsappPhoneNumberId(command.phoneNumberId());
      if (bot.isEmpty() || (bot.get().hasVerifiedAdminPhone()
          && bot.get().adminPhone().orElseThrow().equals(PhoneNumbers.digitsOnly(command.from())))) {
        return;
      }
      Instant receivedAt = command.receivedAt() != null ? command.receivedAt() : clock.now();
      Map<String, Object> data = new LinkedHashMap<>();
      data.put("message_id", command.messageId());
      data.put("from", "+" + command.from().replaceAll("\\D", ""));
      data.put("text", blankToNull(command.text()));
      data.put("button_payload", command.buttonPayload());
      data.put("context_message_id", blankToNull(command.contextMessageId()));
      data.put("received_at", receivedAt.toString());
      webhooks.publish(bot.get().id(), WebhookEventType.MESSAGE_RECEIVED, data);
    } catch (RuntimeException e) {
      log.log(Level.WARNING, "message.received relay failed from=" + PhoneMask.mask(command.from())
          + ": " + e);
    }
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value;
  }
}
