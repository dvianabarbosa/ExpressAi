package com.expressai.application.service.support;

import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.ConversationChannel;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Sends free-form text on a conversation's own channel — WhatsApp threads through the WABA
 *  gateway, Instagram threads through the per-bot-token Instagram gateway. Exists so services
 *  that message customers as a side effect (payment confirmations, pledge acks, batch notices)
 *  don't each re-implement the channel branch — and can't crash an Instagram thread on
 *  {@code whatsappPhoneNumberId().orElseThrow()}. */
@Service
public class ConversationMessenger {

  private final WhatsappGateway whatsapp;
  private final InstagramGateway instagram;

  public ConversationMessenger(WhatsappGateway whatsapp, InstagramGateway instagram) {
    this.whatsapp = Objects.requireNonNull(whatsapp, "whatsapp");
    this.instagram = Objects.requireNonNull(instagram, "instagram");
  }

  /** True when the conversation's channel has a live binding to send through. Callers that treat
   *  messaging as best-effort should gate on this instead of exploding on a missing binding. */
  public boolean canSend(Bot bot, Conversation conversation) {
    return switch (conversation.channel()) {
      case INSTAGRAM -> bot.instagramAccessToken().isPresent();
      case WHATSAPP -> bot.whatsappPhoneNumberId().isPresent();
      // A website visitor only hears from a person, through the web chat relay.
      case WEB -> false;
      // The owner's dashboard thread goes nowhere outside; OwnerThreadMessenger posts there.
      case DASHBOARD, MANAGER -> false;
    };
  }

  /** Sends text on the conversation's channel and returns the provider message id (wamid / IG
   *  mid), or null when the API answered without one.
   *  @throws java.util.NoSuchElementException when the channel has no binding — check
   *  {@link #canSend} first where messaging is best-effort. */
  public String sendText(Bot bot, Conversation conversation, String text) {
    if (conversation.channel() == ConversationChannel.WEB) {
      throw new IllegalStateException("web chat conversations have no automated send path");
    }
    if (conversation.isManager() || conversation.channel() == ConversationChannel.DASHBOARD) {
      throw new IllegalStateException("the dashboard owner thread has no external send path");
    }
    if (conversation.channel() == ConversationChannel.INSTAGRAM) {
      return instagram.sendText(
          bot.instagramAccessToken().orElseThrow(),
          conversation.jid().instagramScopedId(),
          text);
    }
    return whatsapp.sendText(bot.whatsappPhoneNumberId().orElseThrow(), conversation.jid(), text);
  }
}
