package com.expressai.application.service;

import com.expressai.application.port.in.ListInstagramGridUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.InstagramGateway.RecentMedia;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Lists the Lab's grid preview cells: the connected account's real recent media by default, so
 *  the preview next to the pending post shows what the feed actually looks like rather than a
 *  coherence built only from what the Lab has produced.
 *
 *  <p>Falls back to the bot's own recently published Lab posts (each presigned fresh) when the
 *  gateway call comes back empty or throws — a freshly connected account with nothing posted yet,
 *  or a revoked/expired token, must not blank the grid. The gateway's own implementation is
 *  already best-effort (never throws), but this service does not lean on that: it treats "empty"
 *  and "threw" the same way, so a differently-behaved implementation (or a test double) still
 *  gets the fallback. */
@Service
public final class ListInstagramGridService implements ListInstagramGridUseCase {

  private static final Logger log = System.getLogger(ListInstagramGridService.class.getName());
  private static final int GRID_SIZE = 8;

  private final BotRepository bots;
  private final InstagramPostRepository posts;
  private final InstagramGateway instagram;
  private final ObjectStorageGateway storage;
  private final int presignedUrlTtlMinutes;

  public ListInstagramGridService(
      BotRepository bots,
      InstagramPostRepository posts,
      InstagramGateway instagram,
      ObjectStorageGateway storage,
      @Value("${expressai.instagram-lab.presigned-url-ttl-minutes:15}") int presignedUrlTtlMinutes) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.posts = Objects.requireNonNull(posts, "posts");
    this.instagram = Objects.requireNonNull(instagram, "instagram");
    this.storage = Objects.requireNonNull(storage, "storage");
    this.presignedUrlTtlMinutes = presignedUrlTtlMinutes;
  }

  @Override
  public List<GridCell> list(Command command) {
    BotId botId = command.botId();
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(command.requesterId());
    if (!bot.hasCapability(Bot.CAPABILITY_INSTAGRAM_LAB)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INSTAGRAM_LAB);
    }

    List<GridCell> fromInstagram = fetchFromInstagram(bot);
    return fromInstagram.isEmpty() ? fallbackToLabPosts(botId) : fromInstagram;
  }

  private List<GridCell> fetchFromInstagram(Bot bot) {
    return bot.instagramAccessToken().map(token -> {
      try {
        List<RecentMedia> media = instagram.fetchRecentMedia(token, GRID_SIZE);
        return media.stream().map(m -> new GridCell(m.mediaUrl(), m.timestamp())).toList();
      } catch (RuntimeException e) {
        // Redundant with the gateway's own best-effort catch, but this service does not lean on
        // that (see class javadoc) — so it logs independently. Never logs the token.
        log.log(Level.INFO,
            "[Instagram] grid: recent media fetch failed for bot {0}: {1}",
            bot.id().value(), e.getMessage());
        return List.<GridCell>of();
      }
    }).orElse(List.of());
  }

  private List<GridCell> fallbackToLabPosts(BotId botId) {
    return posts.findRecentPublished(botId, GRID_SIZE).stream()
        .map(post -> new GridCell(
            storage.presignGet(
                post.slides().get(0).imageKey(), Duration.ofMinutes(presignedUrlTtlMinutes)),
            post.publishedAt().orElse(post.createdAt())))
        .toList();
  }
}
