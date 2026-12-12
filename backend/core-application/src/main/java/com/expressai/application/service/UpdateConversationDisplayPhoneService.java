package com.expressai.application.service;

import com.expressai.application.port.in.UpdateConversationDisplayPhoneUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.WebhookEventPublisher;
import com.expressai.application.service.support.WebhookPayloads;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.ConversationNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class UpdateConversationDisplayPhoneService
    implements UpdateConversationDisplayPhoneUseCase {

  private final ConversationRepository conversations;
  private final BotRepository bots;
  private final Clock clock;
  private final WebhookEventPublisher webhookEvents;

  public UpdateConversationDisplayPhoneService(
      ConversationRepository conversations, BotRepository bots, Clock clock,
      WebhookEventPublisher webhookEvents) {
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.webhookEvents = Objects.requireNonNull(webhookEvents, "webhookEvents");
  }

  @Override
  public Conversation update(Command command) {
    Conversation conversation = conversations.findById(command.conversationId())
        .orElseThrow(() -> new ConversationNotFoundException(command.conversationId()));
    Bot bot = bots.findById(conversation.botId())
        .orElseThrow(() -> new BotNotFoundException(conversation.botId()));
    bot.assertOwnedBy(command.requesterId());

    conversation.updateDisplayPhone(command.displayPhone(), clock.now());
    Conversation saved = conversations.save(conversation);
    webhookEvents.publish(
        bot.id(), WebhookEventType.CUSTOMER_UPDATED, WebhookPayloads.customer(saved));
    return saved;
  }
}
