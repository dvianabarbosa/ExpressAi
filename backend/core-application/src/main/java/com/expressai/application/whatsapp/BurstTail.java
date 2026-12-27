package com.expressai.application.whatsapp;

import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.enums.MessageRole;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Splits a conversation's recent history into prior context and the current turn, merging a
 *  burst of messages the customer sent in quick succession into one. */
public final class BurstTail {

  private BurstTail() {}

  /** @param historyForAi everything the model sees as prior context, media bubbles included
   *  @param text         the customer's current message; null when the tail holds no user
   *                      messages, meaning something already answered them
   *  @param consumedThrough the newest {@code createdAt} in the tail — the last customer message
   *                      this turn is an answer to. Null exactly when {@code text} is null. The
   *                      reply MUST be stamped strictly after this instant, because the tail rule
   *                      below is a pure function of message ORDER: a reply stamped at completion
   *                      time would sort after a message that arrived while the model was
   *                      thinking, close that message's tail, and the next tick would find an
   *                      empty tail and throw the customer's words away unanswered. See
   *                      {@code IngestIncomingWhatsappMessageService.replyStampFor}. */
  public record Turn(List<Message> historyForAi, String text, Instant consumedThrough) {}

  /** The turn is the trailing run of USER messages — everything after the last non-USER message.
   *  Any non-USER role closes it, not just ASSISTANT: an OWNER message is the owner replying by
   *  hand from the Business app, and the bot must not answer on top of them.
   *
   *  <p>Text messages in that run are joined with newlines and become the turn. Media bubbles stay
   *  in the history instead, because {@code loadInboundImages} reads their storage keys from there
   *  to fetch the bytes — a photo that left the history would lose its image. A run of only media
   *  therefore yields the last bubble's placeholder as the text, which is exactly what a lone
   *  uncaptioned photo has always sent.
   *
   *  <p><b>Ties are resolved as "already answered".</b> History arrives ordered by {@code
   *  createdAt} alone (`findByConversationIdOrderByCreatedAtAsc`), and Postgres' sort is not
   *  stable, so two messages sharing an instant can come back either way round. A USER message
   *  therefore only counts as tail when its {@code createdAt} is STRICTLY after the closing
   *  non-USER message. That matters because the deterministic paths stamp their reply with the
   *  same {@code now} as the customer bubble they answer (see {@code sendDeterministicText}): were
   *  a tie counted as tail, an unlucky sort would have the bot answer a catalog pick or a referral
   *  code a second time with a full LLM turn. Everything this queue must NOT lose arrives
   *  milliseconds later than the reply that closed the previous tail, so nothing real is traded
   *  away. */
  public static Turn split(List<Message> all) {
    all = all.stream().filter(m -> m.origin().orElse(null) != MessageOrigin.WEB_REPLY).toList();
    // A proactive post (owner threads only) answers nothing: split as if it were not there, then
    // hand it back as context.
    List<Message> proactive = all.stream().filter(BurstTail::isProactive).toList();
    List<Message> history = proactive.isEmpty()
        ? all : all.stream().filter(m -> !isProactive(m)).toList();
    int tailStart = history.size();
    while (tailStart > 0 && history.get(tailStart - 1).role() == MessageRole.USER) {
      tailStart--;
    }
    if (tailStart > 0) {
      Instant closedAt = history.get(tailStart - 1).createdAt();
      while (tailStart < history.size()
          && !history.get(tailStart).createdAt().isAfter(closedAt)) {
        tailStart++;
      }
    }
    if (tailStart == history.size()) {
      return new Turn(all, null, null);
    }
    List<Message> tail = history.subList(tailStart, history.size());
    List<Message> priorContext = new ArrayList<>(history.subList(0, tailStart));
    List<String> parts = new ArrayList<>();
    Instant consumedThrough = tail.get(0).createdAt();
    for (Message m : tail) {
      if (m.createdAt().isAfter(consumedThrough)) {
        consumedThrough = m.createdAt();
      }
      if (m.mediaStorageKey().isPresent()) {
        priorContext.add(m);
      } else {
        parts.add(m.content());
      }
    }
    if (parts.isEmpty()) {
      // Media-only burst: the bubble is the message, exactly as the single-photo path always did.
      return new Turn(
          merge(priorContext, proactive), tail.get(tail.size() - 1).content(), consumedThrough);
    }
    return new Turn(merge(priorContext, proactive), String.join("\n", parts), consumedThrough);
  }

  private static boolean isProactive(Message m) {
    return m.origin().orElse(null) == MessageOrigin.PROACTIVE;
  }

  private static List<Message> merge(List<Message> context, List<Message> proactive) {
    if (proactive.isEmpty()) {
      return context;
    }
    List<Message> merged = new ArrayList<>(context);
    merged.addAll(proactive);
    merged.sort(Comparator.comparing(Message::createdAt));
    return merged;
  }
}
