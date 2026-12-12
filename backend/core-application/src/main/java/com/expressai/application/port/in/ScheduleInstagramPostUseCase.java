package com.expressai.application.port.in;

import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import java.time.LocalDateTime;

/** Defers an already-approved Instagram Lab post's publish to a later, owner-chosen local time,
 *  or returns a pending schedule to {@code DRAFT}. Scheduling only postpones a creative the owner
 *  has already reviewed and rendered — nothing here generates anything unattended. The past-guard
 *  and the 60-day horizon guard that decide whether a given instant is schedulable live on {@link
 *  InstagramPost#schedule}, not here. */
public interface ScheduleInstagramPostUseCase {

  record Command(
      UserId requesterId,
      BotId botId,
      InstagramPostId postId,
      LocalDateTime localDateTime,
      String timezone) {}

  InstagramPost schedule(Command command);

  InstagramPost cancel(UserId requesterId, BotId botId, InstagramPostId postId);
}
