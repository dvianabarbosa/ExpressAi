package com.expressai.application.service.support;

import com.expressai.application.port.out.ManagerLinks;
import com.expressai.domain.valuetype.WhatsappJid;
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

/** {@link OwnerThreadMessenger} over the owner channels. */
@Component
public class OwnerThreadDelivery implements OwnerThreadMessenger {

  private final OwnerLines lines;
  private final ManagerNumber number;
  private final ConversationRepository conversations;
  private final WhatsappGateway whatsapp;
  private final ProcessedMessageStore processedMessages;
  private final IdGenerator ids;

  public OwnerThreadDelivery(
      ConversationRepository conversations,
      WhatsappGateway whatsapp,
      ProcessedMessageStore processedMessages,
      IdGenerator ids, OwnerLines lines, ManagerNumber number) {
    this.lines = lines;
    this.number = number;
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
    if (ownerThread.isManager() && lines.manager(bot, ownerThread).isEmpty()) return;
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
    return send(bot, ownerThread, text, null);
  }

  public OwnerLines lines() {
    return lines;
  }

  private record Destination(String id, WhatsappJid jid) {}

  private Destination account(String phone) {
    if (!number.available()) throw new IllegalStateException("manager disabled");
    return new Destination(number.phoneId(), WhatsappJid.of(phone + "@s.whatsapp.net"));
  }

  private Destination destination(Bot bot, Conversation thread) {
    if (!thread.isManager()) {
      return new Destination(bot.whatsappPhoneNumberId().orElseThrow(), thread.jid());
    }
    return account(lines.manager(bot, thread).orElseThrow().phone());
  }

  /** Account-level replies have no assistant thread (link instructions, picker, commands). */
  public void fixed(String phone, String body) {
    Destination to = account(phone);
    whatsapp.sendText(to.id(), to.jid(), body);
  }

  public void list(ManagerLinks.Link link, WhatsappGateway.ListMessage message) {
    if (!lines.current(link)) return;
    Destination to = account(link.phone());
    whatsapp.sendInteractiveList(to.id(), to.jid(), message);
  }

  @Override
  public int prefixLength(Bot bot, Conversation thread) {
    return thread.isManager() ? lines.prefix(bot).length() : 0;
  }

  @Override
  public String sendButtons(Bot bot, Conversation thread, String body,
      List<WhatsappGateway.ReplyButton> buttons) {
    if ((!thread.isManager() && thread.channel() != ConversationChannel.WHATSAPP)
        || !thread.isOwnerAdmin()) throw new IllegalArgumentException("phone thread required");
    String rendered = thread.isManager() ? lines.prefix(bot) + body : body;
    Destination to = destination(bot, thread);
    return whatsapp.sendReplyButtons(to.id(), to.jid(), rendered, buttons);
  }

  @Override
  public boolean reachable(Bot bot, Conversation thread, Instant now) {
    return lines.reachable(bot, thread, now);
  }

  public String send(Bot bot, Conversation thread, String text,
      WhatsappGateway.TemplateMessage template) {
    if (isDashboard(thread)) return null;
    if (template != null) {
      // Operator-managed templates reserve the first body variable for the assistant.
      if (thread.isManager()) {
        var params = new java.util.ArrayList<String>();
        params.add(OwnerLines.name(bot));
        params.addAll(template.bodyParams());
        template = new WhatsappGateway.TemplateMessage(template.name(), template.languageCode(),
            template.headerParams(), params);
      }
      Destination to = destination(bot, thread);
      return whatsapp.sendTemplate(to.id(), to.jid(), template);
    }
    if (!thread.isManager()) {
      return whatsapp.sendText(bot.whatsappPhoneNumberId().orElseThrow(), thread.jid(), text);
    }
    String prefix = lines.prefix(bot);
    String last = null;
    while (!text.isEmpty()) {
      String chunk = OwnerLines.clip(text, 4096 - prefix.length());
      Destination to = destination(bot, thread);
      last = whatsapp.sendText(to.id(), to.jid(), prefix + chunk);
      text = text.substring(chunk.length());
    }
    return last;
  }

  public static boolean isDashboard(Conversation conversation) {
    return conversation.channel() == ConversationChannel.DASHBOARD;
  }
}
