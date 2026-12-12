package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;

/** Meta voicemail lifecycle on a bot's number: owner-triggered re-apply, background submission,
 *  and the once-a-minute resubmit of PENDING rows nobody is provisioning. The request itself is
 *  made by the domain ({@code Bot.configureVoiceCalls}, {@code Bot.requestVoicemailReapply}); this
 *  use case only runs what the row says is pending. */
public interface ProvisionVoicemailUseCase {

  /** Marks the bot PENDING for its current announcement and submits a run. Requires the VOICE_CALLS
   *  capability (403 via {@code CapabilityNotProvisionedException}). */
  Bot reapply(UserId requesterId, BotId botId);

  /** Queues a run for a bot already saved as PENDING. Fire-and-forget. */
  void submit(BotId botId);

  /** Re-queues PENDING rows requested more than five minutes ago. @return how many. */
  int resubmitStale();
}
