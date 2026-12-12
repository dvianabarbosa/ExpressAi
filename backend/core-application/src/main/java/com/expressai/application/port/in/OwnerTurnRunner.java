package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import java.time.Instant;
import java.util.List;

/** Runs one turn of the owner admin agent. Mirrors {@link AiTurnRunner}'s contract (same
 *  history/consumedThrough semantics) so the burst queue can hand either kind of turn to the
 *  right runner without knowing the difference. */
public interface OwnerTurnRunner {

  void runOwnerTurn(
      Bot bot,
      Conversation conversation,
      List<Message> historyForAi,
      String text,
      Instant now,
      Instant consumedThrough);
}
