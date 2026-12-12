package com.expressai.application.port.in;

import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Map;

/** Edits a draft, scheduled or failed Instagram Lab post: the whole slide deck (add, remove,
 *  reorder, retype or re-copy any slide) in one call, or just the caption. A slide re-renders
 *  when its content changed or its drawn page number moved; a caption-only edit never re-renders,
 *  since the caption is never drawn on the artboard. */
public interface EditInstagramPostUseCase {

  /** One requested slide. {@code sourceIndex} is the 0-based index of the stored slide this one
   *  came from — how reorder, delete and add are expressed: a kept slide points at its origin, a
   *  new slide has null, and a deleted slide simply has no entry pointing at it. */
  record SlideEdit(String templateKey, Map<String, String> fields, Integer sourceIndex) {}

  record Command(
      UserId requesterId,
      BotId botId,
      InstagramPostId postId,
      String palette,
      List<SlideEdit> slides,
      String caption,
      List<String> hashtags) {}

  InstagramPost edit(Command command);
}
