package com.expressai.application.service.support;

import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.ActionCard;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** {@link OwnerThreadMessenger} over the owner channels. */
@Component
public class OwnerThreadDelivery implements OwnerThreadMessenger {

  private final OwnerLines lines;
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
    var bubble = ownerThread.appendAssistantMessage(MessageId.of(ids.newId()), text, at,
        proactive ? MessageOrigin.PROACTIVE : null, card);
    conversations.saveOwnerPost(ownerThread);
    String sentId = send(bot, ownerThread, text);
    if (sentId != null && ownerThread.isManager()) {
      conversations.attachWabaMessageId(bubble.id(), sentId);
    }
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

  // Same lifetime as OwnerProposalButtons.shown. Invalidate before sending as well as after:
  // a typed approval racing an in-flight send must ask again.
  private final java.util.Map<WhatsappJid, Object> latest =
      java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<WhatsappJid, Object> e) {
          return size() > 500;
        }
      });

  @Override public boolean latestManagerProposal(Conversation thread, String proposalId) {
    return (OwnerProposalButtons.APPROVE + proposalId).equals(latest.get(thread.jid()));
  }

  private String sent(Destination to, WhatsappJid address, String id) {
    latest.remove(address);
    if (id != null && !id.isBlank()) lines.rememberSend(to.id(), id);
    return id;
  }

  private record Destination(String id, WhatsappJid jid) {}

  private Destination account(String sender, String phone) {
    if (sender == null || sender.isBlank()) throw new IllegalStateException("manager disabled");
    latest.remove(WhatsappJid.ofManager(phone));
    return new Destination(sender, WhatsappJid.of(phone + "@s.whatsapp.net"));
  }

  private Destination destination(Bot bot, Conversation thread) {
    if (!thread.isManager()) {
      if (thread.isOwnerAdmin() && !lines.admitEmployee(bot, thread)) {
        throw new IllegalStateException("employee link revoked");
      }
      return new Destination(bot.whatsappPhoneNumberId().orElseThrow(), thread.jid());
    }
    var link = lines.manager(bot, thread).orElseThrow();
    return account(lines.sender(link), link.phone());
  }

  /** Account-level replies have no assistant thread (link instructions, picker, commands). */
  public void fixed(String sender, String phone, String body) {
    Destination to = account(sender, phone);
    sent(to, WhatsappJid.ofManager(phone), whatsapp.sendText(to.id(), to.jid(), body));
  }

  /** Account template with no assistant prefix or body variables. */
  public String invitation(String sender, String phone, WhatsappGateway.TemplateMessage message) {
    Destination to = account(sender, phone);
    String id = whatsapp.sendTemplateClassified(to.id(), to.jid(), message);
    return sent(to, WhatsappJid.ofManager(phone), id);
  }

  public void list(ManagerLinks.Link link, WhatsappGateway.ListMessage message) {
    if (!lines.current(link)) return;
    Destination to = account(lines.sender(link), link.phone());
    sent(to, WhatsappJid.ofManager(link.phone()), whatsapp.sendInteractiveList(to.id(), to.jid(), message));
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
    if (!thread.isManager()) return whatsapp.sendReplyButtons(to.id(), to.jid(), rendered, buttons);
    // If sends overlap, callback order alone cannot tell us which was displayed last.
    Object pending = new Object();
    latest.put(thread.jid(), pending);
    String id = whatsapp.sendReplyButtons(to.id(), to.jid(), rendered, buttons);
    if (id != null && !id.isBlank()) {
      lines.rememberSend(to.id(), id);
      if (!latest.replace(thread.jid(), pending, buttons.get(0).id())) latest.remove(thread.jid());
    }
    return id;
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
      String id = whatsapp.sendTemplate(to.id(), to.jid(), template);
      return thread.isManager() ? sent(to, thread.jid(), id) : id;
    }
    if (!thread.isManager()) {
      Destination to = destination(bot, thread);
      return whatsapp.sendText(to.id(), to.jid(), text);
    }
    return sendChunks(bot, thread, text, 0, null);
  }

  public String sendChunks(Bot bot, Conversation thread, String text, int offset,
      java.util.function.IntConsumer accepted) {
    String prefix = lines.prefix(bot);
    String last = null;
    text = text.substring(offset);
    while (!text.isEmpty()) {
      String chunk = OwnerLines.clip(text, 4096 - prefix.length());
      Destination to = destination(bot, thread);
      last = whatsapp.sendText(to.id(), to.jid(), prefix + chunk);
      offset += chunk.length();
      if (accepted == null) {
        sent(to, thread.jid(), last);
      } else {
        String id = last;
        int next = offset;
        try {
          lines.withBotLock(bot, () -> {
            sent(to, thread.jid(), id);
            accepted.accept(next);
            return next;
          });
        } catch (RuntimeException failure) {
          throw new AcceptedChunkFailure(failure);
        }
      }
      text = text.substring(chunk.length());
    }
    return last;
  }

  public static boolean isDashboard(Conversation conversation) {
    return conversation.channel() == ConversationChannel.DASHBOARD;
  }

  public static boolean fits(Conversation thread, TemplateSummary template, int bodyParams) {
    return (template.headerFormat() == null || "TEXT".equalsIgnoreCase(template.headerFormat()))
        && template.headerParamCount() == 0
        && template.bodyParamCount() == bodyParams + (thread.isManager() ? 1 : 0);
  }

  /** The provider accepted the chunk. A rollback must leave the delivery claim in place. */
  public static final class AcceptedChunkFailure extends RuntimeException {
    private AcceptedChunkFailure(RuntimeException cause) { super(cause); }
  }
}
