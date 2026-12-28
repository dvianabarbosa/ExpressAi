package com.expressai.application.service;

import com.expressai.application.port.in.SendConversationReplyUseCase;
import com.expressai.application.port.in.WebChatRelayUseCase;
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
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class SendConversationReplyService implements SendConversationReplyUseCase {

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final ProcessedMessageStore processedMessages;
  private final WhatsappGateway whatsapp;
  private final InstagramGateway instagram;
  private final WebChatRelayUseCase webChat;
  private final IdGenerator ids;
  private final Clock clock;

  public SendConversationReplyService(
      BotRepository bots,
      ConversationRepository conversations,
      ProcessedMessageStore processedMessages,
      WhatsappGateway whatsapp,
      InstagramGateway instagram,
      WebChatRelayUseCase webChat,
      IdGenerator ids,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.processedMessages = Objects.requireNonNull(processedMessages, "processedMessages");
    this.whatsapp = Objects.requireNonNull(whatsapp, "whatsapp");
    this.instagram = Objects.requireNonNull(instagram, "instagram");
    this.webChat = Objects.requireNonNull(webChat, "webChat");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Message send(Command command) {
    Conversation conversation = conversations.findById(command.conversationId())
        .orElseThrow(() -> new ConversationNotFoundException(command.conversationId()));
    if (command.expectedBot() != null && (!command.expectedBot().equals(conversation.botId())
        || conversation.isOwnerAdmin())) {
      throw new ConversationNotFoundException(command.conversationId());
    }
    Bot bot = bots.findById(conversation.botId())
        .orElseThrow(() -> new BotNotFoundException(conversation.botId()));
    bot.assertOwnedBy(command.requesterId());
    if (conversation.isManager() || conversation.channel() == ConversationChannel.DASHBOARD) {
      // The owner's own chat with the assistant has no customer on the other end.
      throw new IllegalArgumentException("the assistant thread is written to from its own panel");
    }

    Instant now = clock.now();
    Message reply = conversation.appendManualAssistantMessage(
        MessageId.of(ids.newId()), command.content(), now);
    conversations.save(conversation);

    if (conversation.channel() == ConversationChannel.WEB) {
      // A website visitor: the reply reaches their chat widget through the relay's wire log.
      webChat.deliverToVisitor(conversation, command.content(), now);
      return reply;
    }
    String sentId = conversation.channel() == ConversationChannel.INSTAGRAM
        ? instagram.sendText(
            bot.instagramAccessToken().orElseThrow(),
            conversation.jid().instagramScopedId(),
            command.content())
        : whatsapp.sendText(
            bot.whatsappPhoneNumberId().orElseThrow(), conversation.jid(), command.content());
    if (command.expectedBot() != null && (sentId == null || sentId.isBlank())) {
      throw new IllegalStateException("missing delivery acknowledgement");
    }
    if (sentId != null) {
      conversations.attachWabaMessageId(reply.id(), sentId);
      processedMessages.recordIfAbsent(sentId);
    }
    return reply;
  }
}
