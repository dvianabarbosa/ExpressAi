package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;

/** Publishes a single image post to the feed of the Instagram professional account the bot owner
 *  connected via Business Login. Requires the {@code instagram_business_content_publish}
 *  permission on the stored token. */
public interface PublishInstagramPostUseCase {

  /** {@code imageUrls} must each be publicly reachable without authentication — Meta fetches them
   *  server-side when building the media container(s). One URL publishes a single image; more
   *  than one publishes a carousel. */
  record Command(UserId requesterId, BotId botId, List<String> imageUrls, String caption) {
    public Command {
      imageUrls = List.copyOf(Objects.requireNonNull(imageUrls, "imageUrls"));
      if (imageUrls.isEmpty()) {
        throw new IllegalArgumentException("imageUrls must not be empty");
      }
    }

    /** Single-image form — the original call shape. */
    public Command(UserId requesterId, BotId botId, String imageUrl, String caption) {
      this(requesterId, botId, List.of(imageUrl), caption);
    }
  }

  /** Returns the published media id. */
  String publish(Command command);
}
