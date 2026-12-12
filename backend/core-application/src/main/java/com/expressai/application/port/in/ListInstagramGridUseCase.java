package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;

/** Lists the cells for the Lab's grid preview: the connected account's real recent media, so the
 *  preview shows what the feed will actually look like next to the pending post rather than a
 *  coherence built only from what the Lab itself has produced. Falls back to the bot's own
 *  recently published Lab posts when the real feed can't be read (see {@code
 *  ListInstagramGridService}). */
public interface ListInstagramGridUseCase {

  record Command(UserId requesterId, BotId botId) {}

  /** One grid cell: a browser-loadable image URL (public feed media, or a freshly presigned Lab
   *  post) and when it was taken/published, for chronological ordering. */
  record GridCell(String imageUrl, Instant takenAt) {}

  List<GridCell> list(Command command);
}
