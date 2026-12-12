package com.expressai.application.port.in;

import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;

/** Regenerates one slide's source photo from its already-stored {@code image_brief} — a fresh
 *  Gemini illustration for the same words, without the owner having to re-type them. Legal only
 *  on a photo-template slide that actually carries a brief; the picture and the render it drives
 *  both land under a new object key, the same as every other Lab mutation.
 *
 *  <p>Priced as part of the generation the post already spent, not a new one: no quota charge and
 *  no daily-cap check — see {@code InstagramLabQuotas} for what those gate instead. */
public interface RegenerateSlidePhotoUseCase {

  record Command(UserId requesterId, BotId botId, InstagramPostId postId, int slideIndex) {}

  InstagramPost regenerate(Command command);
}
