package com.expressai.scheduling;

import com.expressai.application.port.in.RefreshInstagramTokensUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Daily cron keeping long-lived Instagram tokens fresh (see RefreshInstagramTokensService).
 *  Same single-node caveat as {@link DailyReminderScheduler}; the refresh is idempotent, so a
 *  double run is harmless. */
@Component
public class InstagramTokenRefreshScheduler {

  private static final Logger log = LoggerFactory.getLogger(InstagramTokenRefreshScheduler.class);

  private final RefreshInstagramTokensUseCase refreshTokens;

  public InstagramTokenRefreshScheduler(RefreshInstagramTokensUseCase refreshTokens) {
    this.refreshTokens = refreshTokens;
  }

  @Scheduled(cron = "${expressai.instagram.token-refresh-cron:0 0 4 * * *}")
  public void tick() {
    try {
      RefreshInstagramTokensUseCase.Result result = refreshTokens.run();
      if (result.considered() > 0) {
        log.info("instagram-token-refresh tick: considered={} refreshed={} failed={}",
            result.considered(), result.refreshed(), result.failed());
      }
    } catch (RuntimeException ex) {
      log.error("instagram-token-refresh tick failed", ex);
    }
  }
}
