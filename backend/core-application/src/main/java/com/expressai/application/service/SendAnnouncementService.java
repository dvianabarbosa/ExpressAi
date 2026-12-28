package com.expressai.application.service;

import com.expressai.application.button.ButtonActionPayload;
import com.expressai.application.port.in.SendAnnouncementUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.BroadcastRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.TemplateButtonActionRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Broadcast;
import com.expressai.domain.entity.TemplateButtonAction;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.BroadcastRecipientId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Sends a chosen approved template to an operator-selected subset of the bot's contacts and records
 *  the campaign as a {@link Broadcast} so delivery/read status can be tracked per recipient. Mirrors
 *  the recorded-and-tracked send approach of {@link SendContactBroadcastService} but with an explicit
 *  template, explicit variable values and an explicit recipient list. Unlike the daily blast, a
 *  deliberately-selected contact is messaged even when its bot is paused. */
@Service
public final class SendAnnouncementService implements SendAnnouncementUseCase {

  private static final Logger log = System.getLogger(SendAnnouncementService.class.getName());

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final BroadcastRepository broadcasts;
  private final WhatsappGateway whatsapp;
  private final TemplateButtonActionRepository buttonActions;
  private final TemplateHeaderImageMediaUploader headerImageMedia;
  private final ProcessedMessageStore processedMessages;
  private final IdGenerator ids;
  private final Clock clock;

  public SendAnnouncementService(
      BotRepository bots,
      ConversationRepository conversations,
      BroadcastRepository broadcasts,
      WhatsappGateway whatsapp,
      TemplateButtonActionRepository buttonActions,
      TemplateHeaderImageMediaUploader headerImageMedia,
      ProcessedMessageStore processedMessages,
      IdGenerator ids,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots);
    this.conversations = Objects.requireNonNull(conversations);
    this.broadcasts = Objects.requireNonNull(broadcasts);
    this.whatsapp = Objects.requireNonNull(whatsapp);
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

    var approved = command.approved();
    if (approved != null) {
      if (!phoneNumberId.equals(approved.sender())
          || !approved.recipients().keySet().equals(java.util.Set.copyOf(command.recipients()))
          || approved.recipients().size() != command.recipients().size()) throw new IllegalStateException();
      for (var id : command.recipients()) {
        conversations.findById(id).filter(c -> id.equals(c.id()) && bot.id().equals(c.botId())
            && c.jid().equals(approved.recipients().get(id)) && !c.isMarketingOptedOut()
            && !c.isHidden() && !c.isOwnerAdmin() && c.channel() == ConversationChannel.WHATSAPP)
            .orElseThrow();
      }
    }

    // Button payloads come from the template's action bindings when configured; otherwise fall back
    // to whatever the composer computed (legacy unsubscribe heuristic).
    List<TemplateButtonAction> bindings =
        buttonActions.findByBotIdAndTemplateName(bot.id(), command.templateName());
    List<String> buttonPayloads = bindings.isEmpty()
        ? command.quickReplyPayloads()
        : ButtonActionPayload.payloadsFor(bindings);

    // Image-header templates: upload the stored image once and reuse the media id for every
    // recipient. A failed upload fails the whole run before anything is recorded or sent.
    String headerImageMediaId = headerImageMedia
        .uploadFor(bot.id(), phoneNumberId, command.templateName())
        .orElse(null);

    Instant now = clock.now();
    Broadcast broadcast = Broadcast.create(
        BroadcastId.of(ids.newId()), bot.id(), command.templateName(), command.language(),
        command.headerParams(), command.bodyParams(), now);
    broadcasts.save(broadcast);

    int total = 0;
    int sent = 0;
    for (ConversationId conversationId : command.recipients()) {
      Conversation convo = conversations.findById(conversationId).orElse(null);
      if (convo == null || !bot.id().equals(convo.botId()) || !conversationId.equals(convo.id())) continue;
      if (approved != null && !convo.jid().equals(approved.recipients().get(conversationId))) {
        throw new IllegalStateException();
      }
      // Honour marketing opt-out: a contact who unsubscribed must never receive an announcement,
      // even if the operator selects them. Skipped silently — not counted or recorded.
      if (convo.isMarketingOptedOut()) continue;
      // A conversation hidden after the composer was opened must not receive the send either.
      if (convo.isHidden()) continue;
      // The owner's own admin thread — linked or not — is never a broadcast recipient. An
      // unlinked one is visible in the list (spec 2026-09-05 v2), so the composer could hand
      // its id over; refused here regardless of what the UI did.
      if (convo.isOwnerAdmin()) continue;
      // Announcements are WhatsApp templates AND Instagram policy forbids business-initiated
      // messages — Instagram threads never receive broadcasts, even if the operator picks them.
      if (convo.channel() != ConversationChannel.WHATSAPP) continue;
      total++;
      if (deliver(broadcast, convo, phoneNumberId, command, buttonPayloads, headerImageMediaId,
          now)) {
        sent++;
      }
    }
    return new Result(broadcast.id(), total, sent);
  }

  private boolean deliver(
      Broadcast broadcast, Conversation convo, String phoneNumberId, Command command,
      List<String> buttonPayloads, String headerImageMediaId, Instant now) {
    String marker = command.bodyParams().isEmpty() && command.headerParams().isEmpty()
        ? "[" + command.templateName() + "]"
        : "[" + command.templateName() + "] "
            + String.join(" · ", concat(command.headerParams(), command.bodyParams()));
    Message persisted = convo.appendAssistantMessage(
        MessageId.of(ids.newId()), marker, now, com.expressai.domain.enums.MessageOrigin.BULK);
    conversations.save(convo);

    BroadcastRecipientId recipientId = BroadcastRecipientId.of(ids.newId());
    broadcast.addRecipient(recipientId, convo.id(), convo.jid(), persisted.id(), now);
    broadcasts.save(broadcast);

    String wamid;
    try {
      wamid = whatsapp.sendTemplate(
          phoneNumberId, convo.jid(),
          new WhatsappGateway.TemplateMessage(
              command.templateName(), command.language(),
              headerImageMediaId != null ? List.of() : command.headerParams(),
              command.bodyParams(), buttonPayloads, headerImageMediaId));
    } catch (RuntimeException ex) {
      String reason = failureText(ex);
      conversations.markMessageFailed(persisted.id(), reason);
      broadcasts.markRecipientFailed(recipientId, reason);
      log.log(Level.WARNING, "[announcement] send failed convo=" + convo.id().value() + ": " + ex);
      return false;
    }
    if (wamid != null) {
      conversations.attachWabaMessageId(persisted.id(), wamid);
      broadcasts.attachRecipientWabaMessageId(recipientId, wamid);
      // Register our own sent wamid so a Coexistence echo of this send is recognised as ours and
      // does not pause the bot (IngestOwnerEchoService dedupes on it). Essential here: the row
      // stores a template marker, not the delivered text, so that service's content-match guard
      // can never recognise this send — without the wamid a blast would pause every recipient.
      processedMessages.recordIfAbsent(wamid);
    }
    return command.approved() == null || (wamid != null && !wamid.isBlank());
  }

  private static List<String> concat(List<String> a, List<String> b) {
    return java.util.stream.Stream.concat(a.stream(), b.stream()).toList();
  }

  private static String failureText(RuntimeException ex) {
    String msg = ex.getMessage();
    if (msg == null || msg.isBlank()) {
      msg = ex.getClass().getSimpleName();
    }
    return msg.length() > 1000 ? msg.substring(0, 1000) : msg;
  }
}
