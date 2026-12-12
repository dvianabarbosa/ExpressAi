package com.expressai.application.port.in;

import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;

/** Retries generation for a post whose previous attempt failed before producing any creative.
 *
 *  <p>Applies the same owner/capability/pair guard every other Lab mutation applies (see {@code
 *  RetryInstagramGenerationService}), then re-runs the same request-thread/worker hand-off {@link
 *  GenerateInstagramPostUseCase} uses: the row flips back to {@code GENERATING} synchronously and
 *  the actual model call, renders and uploads happen off-thread.
 *
 *  <p>Only a {@code FAILED} row with no slides is eligible. A {@code FAILED} row that already
 *  holds slides failed to <em>publish</em>, not to generate — retrying generation over it would
 *  throw away creative the owner may still want; that case is refused here and the owner is
 *  pointed at Publish instead. */
public interface RetryInstagramGenerationUseCase {

  record Command(UserId requesterId, BotId botId, InstagramPostId postId) {}

  InstagramPost retry(Command command);
}
