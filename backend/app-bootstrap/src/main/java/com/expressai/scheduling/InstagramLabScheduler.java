package com.expressai.scheduling;

import com.expressai.application.port.in.RunDueInstagramPostsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** One-minute cron firing every Instagram Lab post whose scheduled time has arrived (see
 *  RunDueInstagramPostsService). Same single-node caveat as {@link DailyReminderScheduler}: this
 *  scheduler does NOT coordinate across instances. If the backend is ever run in &gt;1 replica,
 *  swap in ShedLock (or move scheduling out-of-process). */
@Component
public class InstagramLabScheduler {

  private static final Logger log = LoggerFactory.getLogger(InstagramLabScheduler.class);

  private final RunDueInstagramPostsUseCase runDuePosts;

  public InstagramLabScheduler(RunDueInstagramPostsUseCase runDuePosts) {
    this.runDuePosts = runDuePosts;
  }

  @Scheduled(cron = "${expressai.instagram-lab.due-post-cron:0 * * * * *}")
  public void tick() {
    try {
      RunDueInstagramPostsUseCase.Result result = runDuePosts.run();
      if (result.considered() > 0 || result.timedOut() > 0) {
        log.info("instagram-lab tick: considered={} published={} failed={} timedOut={}",
            result.considered(), result.published(), result.failed(), result.timedOut());
      }
    } catch (RuntimeException ex) {
      log.error("instagram-lab tick failed", ex);
    }
  }
}
