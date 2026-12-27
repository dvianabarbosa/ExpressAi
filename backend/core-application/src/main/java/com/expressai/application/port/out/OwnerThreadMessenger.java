package com.expressai.application.port.out;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.ActionCard;
import java.time.Instant;
import java.util.List;

/** The one way anything reaches an owner thread. A WhatsApp admin thread is sent a message; the
 *  dashboard owner thread only gains a bubble. Nothing may call the WhatsApp gateway for an owner
 *  thread directly: an assistant without a number has a dashboard thread too. */
public interface OwnerThreadMessenger {

  /** Appends the bubble, saves the thread and sends it on the thread's channel.
   *
   *  @param proactive true when nothing the owner wrote is being answered */
  void post(Bot bot, Conversation ownerThread, String text, Instant at, boolean proactive);

  /** As {@link #post(Bot, Conversation, String, Instant, boolean)}, with a connect card on the
   *  bubble. A card is drawn by the dashboard only; the WhatsApp admin thread gets the text.
   *
   *  @param card null for a plain bubble */
  void post(Bot bot, Conversation ownerThread, String text, Instant at, boolean proactive,
      ActionCard card);

  /** The external send alone, for callers that order the bubble and the send themselves.
   *
   *  @return the provider message id, or null on the dashboard thread */
  String send(Bot bot, Conversation ownerThread, String text);

  /** WhatsApp only. Returns the provider id of the interactive message. */
  String sendButtons(Bot bot, Conversation thread, String body,
      List<WhatsappGateway.ReplyButton> buttons);

  /** Whether free-form text can reach the thread now: always on the dashboard, and on WhatsApp
   *  only with a number and inside the 24h window. */
  boolean reachable(Bot bot, Conversation ownerThread, Instant now);

  /** Space reserved for the delivery-only assistant label. */
  default int prefixLength(Bot bot, Conversation thread) {
    return 0;
  }

  /** True only while this proposal is the latest send on the physical manager chat. */
  boolean latestManagerProposal(Conversation thread, String proposalId);
}
