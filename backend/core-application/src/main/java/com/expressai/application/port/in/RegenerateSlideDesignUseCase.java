package com.expressai.application.port.in;

import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;

/** Regenerates one AI-designed slide from scratch, from its already-stored {@code design_brief}
 *  and copy — a fresh poster for the same words and the same design direction, without the owner
 *  re-typing anything. Unlike generation itself, a regenerate never chains off another slide's
 *  image: each call composes independently, steered only by the bot's logo (when it has one) and
 *  the slide's own brief.
 *
 *  <p>Legal only on a post whose {@link com.expressai.domain.enums.DesignMode} is {@code AI} —
 *  a {@code TEMPLATE} post has no design to regenerate, its slides are re-rendered through
 *  {@code EditInstagramPostService} instead.
 *
 *  <p>Priced as part of the generation the post already spent, not a new one: no quota charge and
 *  no daily-cap check — see {@code InstagramLabQuotas} for what those gate instead. */
public interface RegenerateSlideDesignUseCase {

  record Command(UserId requesterId, BotId botId, InstagramPostId postId, int slideIndex) {}

  InstagramPost regenerate(Command command);
}
