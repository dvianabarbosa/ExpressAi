package com.expressai.application.service.support;

import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.ActionCard;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.id.MessageId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** {@link OwnerThreadMessenger} over the two owner channels. */
@Component
public class OwnerThreadDelivery implements OwnerThreadMessenger {

  private final ConversationRepository conversations;
  private final WhatsappGateway whatsapp;
  private final ProcessedMessageStore processedMessages;
  private final IdGenerator ids;

  public OwnerThreadDelivery(
      ConversationRepository conversations,
      WhatsappGateway whatsapp,
      ProcessedMessageStore processedMessages,
      IdGenerator ids) {
    this.conversations = Objects.requireNonNull(conversations);
    this.whatsapp = Objects.requireNonNull(whatsapp);
    this.processedMessages = processedMessages;
    this.ids = Objects.requireNonNull(ids);
  }

  @Override
  public void post(Bot bot, Conversation ownerThread, String text, Instant at, boolean proactive) {
    post(bot, ownerThread, text, at, proactive, null);
  }

  @Override
  public void post(Bot bot, Conversation ownerThread, String text, Instant at, boolean proactive,
      ActionCard card) {
    ownerThread.appendAssistantMessage(MessageId.of(ids.newId()), text, at,
        proactive ? MessageOrigin.PROACTIVE : null, card);
    conversations.save(ownerThread);
    String sentId = send(bot, ownerThread, text);
    if (sentId != null && processedMessages != null) {
      processedMessages.recordIfAbsent(sentId);
    }
  }

  @Override
  public String send(Bot bot, Conversation ownerThread, String text) {
    return send(whatsapp, bot, ownerThread, text);
  }

  @Override
  public String sendButtons(Bot bot, Conversation thread, String body,
      List<WhatsappGateway.ReplyButton> buttons) {
    if (thread.channel() != ConversationChannel.WHATSAPP || !thread.isOwnerAdmin()) {
      throw new IllegalArgumentException("WhatsApp owner thread required");
    }
    return whatsapp.sendReplyButtons(
        bot.whatsappPhoneNumberId().orElseThrow(), thread.jid(), body, buttons);
  }

  @Override
  public boolean reachable(Bot bot, Conversation ownerThread, Instant now) {
    return isReachable(bot, ownerThread, now);
  }

  /** The channel half of {@link #send}, for services that hold only the WhatsApp gateway. */
  public static String send(
      WhatsappGateway whatsapp, Bot bot, Conversation ownerThread, String text) {
    return send(whatsapp, bot, ownerThread, text, null);
  }

  /** An approved template, when supplied, replaces only the WhatsApp delivery. */
  public static String send(WhatsappGateway whatsapp, Bot bot, Conversation ownerThread,
      String text, WhatsappGateway.TemplateMessage template) {
    if (isDashboard(ownerThread)) {
      return null;
    }
    String phoneId = bot.whatsappPhoneNumberId().orElseThrow();
    return template == null
        ? whatsapp.sendText(phoneId, ownerThread.jid(), text)
        : whatsapp.sendTemplate(phoneId, ownerThread.jid(), template);
  }

  public static boolean isReachable(Bot bot, Conversation ownerThread, Instant now) {
    return isDashboard(ownerThread)
        || (bot.whatsappPhoneNumberId().isPresent() && ownerThread.withinServiceWindow(now));
  }

  public static boolean isDashboard(Conversation conversation) {
    return conversation.channel() == ConversationChannel.DASHBOARD;
  }
}
