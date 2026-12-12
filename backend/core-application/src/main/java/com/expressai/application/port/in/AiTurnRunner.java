package com.expressai.application.port.in;

import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.IngestResult;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import java.time.Instant;
import java.util.List;

/** Runs one AI turn for a conversation. Split out of the ingest path so the burst worker can run
 *  a turn long after the webhook request that queued it has returned. */
public interface AiTurnRunner {

  /** @param historyForAi prior context for the model, media bubbles included
   *  @param text         the customer's current message — for a merged burst, every text message
   *                      of the burst joined with newlines
   *  @param now          wall-clock time, for the prompt's time/cut-off context
   *  @param consumedThrough the {@code createdAt} of the newest message this turn answers (
   *                      {@code BurstTail.Turn.consumedThrough}, or simply {@code now} when the
   *                      caller just appended the bubble itself). The reply is stamped from this,
   *                      NOT from the clock at completion time: a reply stamped when the LLM
   *                      returned would sort after any message that arrived mid-turn, close that
   *                      message's burst tail, and the next tick would drop it unanswered. */
  IngestResult runAiTurn(
      Bot bot,
      Conversation conversation,
      List<Message> historyForAi,
      String text,
      Instant now,
      Instant consumedThrough);
}
