package com.expressai.scheduling;

import com.expressai.application.port.in.DetectEmailRepliesUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** One-minute cron polling every bot's mailbox for replies to owner-sent emails and alerting the
 *  owner on WhatsApp (see DetectEmailRepliesService, spec 2026-09-01-owner-mailbox-reading). Same
 *  single-node caveat as {@link DailyReminderScheduler} / {@link InstagramLabScheduler}: this
 *  scheduler does NOT coordinate across instances. If the backend is ever run in &gt;1 replica,
 *  swap in ShedLock (or move scheduling out-of-process). */
@Component
public class EmailReplyScheduler {

  private static final Logger log = LoggerFactory.getLogger(EmailReplyScheduler.class);

  private final DetectEmailRepliesUseCase detectReplies;

  public EmailReplyScheduler(DetectEmailRepliesUseCase detectReplies) {
    this.detectReplies = detectReplies;
  }

  @Scheduled(cron = "${expressai.email-replies.detect-cron:0 * * * * *}")
  public void tick() {
    try {
      DetectEmailRepliesUseCase.Result result = detectReplies.run();
      if (result.repliesDetected() > 0 || result.alertsHeld() > 0 || result.alertsFailed() > 0) {
        log.info("email-replies tick: bots={} replies={} sent={} held={} failed={}",
            result.botsChecked(), result.repliesDetected(), result.alertsSent(),
            result.alertsHeld(), result.alertsFailed());
      }
    } catch (RuntimeException ex) {
      log.error("email-replies tick failed", ex);
    }
  }
}
