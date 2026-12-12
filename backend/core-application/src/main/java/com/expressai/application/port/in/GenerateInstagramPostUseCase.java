package com.expressai.application.port.in;

import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;

/** Starts one Instagram post: the guards that must be answered while the owner is watching, and
 *  a row to watch the rest happen on. The owner always sees the result before anything reaches
 *  their feed.
 *
 *  <p>Returns a {@code GENERATING} row with no slides yet — the brief, the illustrations and the
 *  renders run asynchronously and flip that row to {@code DRAFT} (or {@code FAILED}) when they
 *  finish. Callers must not assume the returned post has an image. */
public interface GenerateInstagramPostUseCase {

  /** @param ownerNote the owner's steer for today; may be null.
   *  @param designNote the owner's visual steer for an AI-designed post, applied to every slide;
   *                    may be null, and meaningless when {@code designMode} is TEMPLATE.
   *  @param carousel when true, generate a multi-slide carousel instead of a single image.
   *  @param designMode TEMPLATE renders one of our hand-designed artboards; AI hands the whole
   *                     card to the image model. */
  record Command(
      UserId requesterId, BotId botId, String ownerNote, String designNote, boolean carousel,
      DesignMode designMode) {

    /** Back-compat for callers before the design note existed. */
    public Command(
        UserId requesterId, BotId botId, String ownerNote, boolean carousel,
        DesignMode designMode) {
      this(requesterId, botId, ownerNote, null, carousel, designMode);
    }

    /** Back-compat for callers before AI design mode existed: always TEMPLATE. */
    public Command(UserId requesterId, BotId botId, String ownerNote, boolean carousel) {
      this(requesterId, botId, ownerNote, null, carousel, DesignMode.TEMPLATE);
    }

    /** Back-compat for callers before carousel mode existed: always single-image, TEMPLATE. */
    public Command(UserId requesterId, BotId botId, String ownerNote) {
      this(requesterId, botId, ownerNote, null, false, DesignMode.TEMPLATE);
    }
  }

  InstagramPost generate(Command command);
}
