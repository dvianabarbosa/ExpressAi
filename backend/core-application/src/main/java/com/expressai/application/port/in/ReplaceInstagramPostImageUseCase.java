package com.expressai.application.port.in;

import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;

/** Replaces a Lab post's image with an owner-uploaded JPEG — a retouched export of the render.
 *  The brief (template, palette, fields, caption) is left untouched; a later creative edit
 *  re-renders from it and discards the upload, which the entity records via
 *  {@link InstagramPost#customImage()} so the dashboard can warn first. */
public interface ReplaceInstagramPostImageUseCase {

  record Command(
      UserId requesterId, BotId botId, InstagramPostId postId, int slideIndex, byte[] bytes) {}

  InstagramPost replace(Command command);
}
