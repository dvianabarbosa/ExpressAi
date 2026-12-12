package com.expressai.scheduling;

import com.expressai.application.port.in.RefreshWebsiteKnowledgeUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** One-minute tick re-queueing website fetches left PENDING for over five minutes (a restart
 *  between save and fetch, or a queue drained by a deploy). The fetch itself runs on
 *  {@code websiteKnowledgeExecutor}; this tick only submits. Same single-node caveat as
 *  {@link InstagramLabScheduler}. */
@Component
public class WebsiteKnowledgeScheduler {

  private static final Logger log = LoggerFactory.getLogger(WebsiteKnowledgeScheduler.class);

  private final RefreshWebsiteKnowledgeUseCase refresh;

  public WebsiteKnowledgeScheduler(RefreshWebsiteKnowledgeUseCase refresh) {
    this.refresh = refresh;
  }

  @Scheduled(cron = "${expressai.website-knowledge.resubmit-cron:0 * * * * *}")
  public void tick() {
    try {
      int resubmitted = refresh.resubmitStale();
      if (resubmitted > 0) {
        log.info("website-knowledge tick: resubmitted={}", resubmitted);
      }
    } catch (RuntimeException ex) {
      log.error("website-knowledge tick failed", ex);
    }
  }
}
