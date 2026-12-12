package com.expressai.application.port.in;

import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;

/** Publishes an Instagram Lab post now, whether it is a fresh draft or a scheduled post the owner
 *  chose not to wait on. A failed attempt is recorded on the post rather than thrown back at the
 *  caller — see {@code PublishInstagramLabPostService#publishClaimed}. */
public interface PublishInstagramLabPostUseCase {

  record Command(UserId requesterId, BotId botId, InstagramPostId postId) {}

  InstagramPost publish(Command command);
}
