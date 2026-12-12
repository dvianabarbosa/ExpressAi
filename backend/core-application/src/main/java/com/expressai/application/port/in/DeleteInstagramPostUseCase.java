package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;

/** Permanently removes an Instagram Lab post — draft, scheduled, or otherwise. Applies the same
 *  owner/capability/pair guard every other Lab use case applies before touching a post; see
 *  {@code DeleteInstagramPostService}. */
public interface DeleteInstagramPostUseCase {

  record Command(UserId requesterId, BotId botId, InstagramPostId postId) {}

  void delete(Command command);
}
