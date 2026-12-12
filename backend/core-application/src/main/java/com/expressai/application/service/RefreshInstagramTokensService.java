package com.expressai.application.service;

import com.expressai.application.port.in.RefreshInstagramTokensUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.InstagramOAuthClient;
import com.expressai.application.port.out.InstagramOAuthClient.LongLivedToken;
import com.expressai.domain.entity.Bot;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Refreshes long-lived Instagram tokens entering their expiry window. A 60-day token refreshed
 *  inside the last 10 days is always &gt;24h old, satisfying Meta's minimum-age rule. Best-effort
 *  per bot: one broken token never blocks the rest, and a failure only leaves the row as-is — the
 *  dashboard derives "reconnect needed" from {@code instagramTokenExpiresAt}, and the bot's
 *  WhatsApp channel is unaffected. */
@Service
public final class RefreshInstagramTokensService implements RefreshInstagramTokensUseCase {

  private static final Logger log = System.getLogger(RefreshInstagramTokensService.class.getName());

  /** Refresh once the token has less than this long to live. */
  static final Duration REFRESH_WINDOW = Duration.ofDays(10);

  private final BotRepository bots;
  private final InstagramOAuthClient oauth;
  private final Clock clock;

  public RefreshInstagramTokensService(
      BotRepository bots, InstagramOAuthClient oauth, Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.oauth = Objects.requireNonNull(oauth, "oauth");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Result run() {
    Instant now = clock.now();
    int considered = 0;
    int refreshed = 0;
    int failed = 0;
    for (Bot bot : bots.findAllInstagramConnected()) {
      String token = bot.instagramAccessToken().orElse(null);
      Instant expiresAt = bot.instagramTokenExpiresAt().orElse(null);
      if (token == null || expiresAt == null) {
        continue;
      }
      if (expiresAt.isBefore(now)) {
        // Expired tokens cannot be refreshed — the owner must re-run Business Login.
        log.log(Level.WARNING,
            "instagram token expired for bot {0} (@{1}) — reconnect required",
            bot.id().value(), bot.instagramUsername().orElse("?"));
        continue;
      }
      if (expiresAt.isAfter(now.plus(REFRESH_WINDOW))) {
        continue;
      }
      considered++;
      try {
        LongLivedToken renewed = oauth.refresh(token);
        bot.refreshInstagramToken(
            renewed.accessToken(), now.plusSeconds(renewed.expiresInSeconds()), now);
        bots.save(bot);
        refreshed++;
      } catch (RuntimeException ex) {
        failed++;
        log.log(Level.ERROR,
            "instagram token refresh failed for bot " + bot.id().value(), ex);
      }
    }
    return new Result(considered, refreshed, failed);
  }
}
