package com.expressai.application.port.in;

import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;

/** Replaces one slide's <em>source photo</em> with an owner upload — JPEG or PNG — and re-renders
 *  just that slide from it. Distinct from {@link ReplaceInstagramPostImageUseCase}, which swaps
 *  the whole rendered composite for a retouched export: this one only makes sense on a
 *  photo-template slide ({@code photo-card}, {@code photo-menu}, {@code carousel-photo-item}),
 *  and the artboard still draws the copy around whatever picture lands here. */
public interface ReplaceSlidePhotoUseCase {

  record Command(
      UserId requesterId, BotId botId, InstagramPostId postId, int slideIndex, byte[] bytes,
      String contentType) {}

  InstagramPost replace(Command command);
}
