package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;

/** Mints a short-lived, authenticated URL the owner's browser can load to preview a Lab post's
 *  rendered image. The bucket is not anonymously readable, so this is the only way to see the
 *  bytes without going through the backend. */
public interface InstagramPostPreviewUrlUseCase {

  record Command(UserId requesterId, BotId botId, InstagramPostId postId, int slideIndex) {}

  /** @return a presigned GET URL. Treat it as a bearer credential for the object — never log it. */
  String previewUrl(Command command);
}
