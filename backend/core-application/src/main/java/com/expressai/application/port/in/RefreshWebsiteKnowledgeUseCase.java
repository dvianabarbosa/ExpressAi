package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;

/** Website knowledge brief lifecycle: owner-triggered refresh, background submission, and the
 *  once-a-minute resubmit of PENDING rows nobody is fetching. */
public interface RefreshWebsiteKnowledgeUseCase {

  /** Marks the bot PENDING and submits a fetch. @throws IllegalStateException without a website. */
  Bot refresh(UserId requesterId, BotId botId);

  /** Queues a fetch for a bot already saved as PENDING. Fire-and-forget. */
  void submit(BotId botId);

  /** Re-queues PENDING rows requested more than five minutes ago. @return how many. */
  int resubmitStale();
}
