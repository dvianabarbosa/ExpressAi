package com.expressai.application.service;

import com.expressai.application.port.in.SendApiMessageUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.exception.MessagingWindowClosedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Public-API send: the caller is the bot itself (API key), so authorization is "does this
 * conversation belong to the key's bot" instead of owner identity. Mirrors
 * {@link SendConversationReplyService} mechanics; additionally pre-checks the WhatsApp 24h
 * window so third-party callers get a machine-readable 422 instead of a silent Meta rejection.
 */
@Service
public final class SendApiMessageService implements SendApiMessageUseCase {

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final ProcessedMessageStore processedMessages;
  private final WhatsappGateway whatsapp;
  private final InstagramGateway instagram;
  private final IdGenerator ids;
  private final Clock clock;

  public SendApiMessageService(
      BotRepository bots,
      ConversationRepository conversations,
      ProcessedMessageStore processedMessages,
      WhatsappGateway whatsapp,
      InstagramGateway instagram,
      IdGenerator ids,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.processedMessages = Objects.requireNonNull(processedMessages, "processedMessages");
    this.whatsapp = Objects.requireNonNull(whatsapp, "whatsapp");
    this.instagram = Objects.requireNonNull(instagram, "instagram");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Map<String, Object> send(BotId botId, ConversationId customerId, String text) {
    if (text == null || text.isBlank()) {
      throw new IllegalArgumentException("text must not be blank");
    }
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    if (!bot.hasCapability(Bot.CAPABILITY_INTEGRATIONS)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INTEGRATIONS);
    }
    Conversation conversation = conversations.findById(customerId)
        .filter(c -> c.botId().equals(botId))
        .orElseThrow(() -> new ConversationNotFoundException(customerId));

    if (conversation.isManager() || conversation.channel() == ConversationChannel.DASHBOARD) {
      throw new ConversationNotFoundException(customerId);
    }
    if (conversation.channel() == ConversationChannel.WEB) {
      // A website visitor is answered by a person (dashboard or swipe-reply), not by automation.
      throw new IllegalArgumentException(
          "web chat conversations are answered from the dashboard, not the messages API");
    }
    Instant now = clock.now();
    if (conversation.channel() != ConversationChannel.INSTAGRAM
        && !conversation.withinServiceWindow(now)) {
      throw new MessagingWindowClosedException(customerId);
    }

    // Plain assistant append, NOT appendManualAssistantMessage: an API send is machine
    // automation alongside the bot, not a human takeover, so it must not pause the bot.
    Message reply = conversation.appendAssistantMessage(MessageId.of(ids.newId()), text, now);
    conversations.save(conversation);

    String sentId = conversation.channel() == ConversationChannel.INSTAGRAM
        ? instagram.sendText(
            bot.instagramAccessToken().orElseThrow(),
            conversation.jid().instagramScopedId(),
            text)
        : whatsapp.sendText(
            bot.whatsappPhoneNumberId().orElseThrow(), conversation.jid(), text);
    if (sentId != null) {
      conversations.attachWabaMessageId(reply.id(), sentId);
      processedMessages.recordIfAbsent(sentId);
    }

    Map<String, Object> data = new LinkedHashMap<>();
    data.put("id", reply.id().value());
    data.put("customer_id", customerId.value());
    data.put("text", text);
    data.put("created_at", now.toString());
    return data;
  }
}
