package com.expressai.scheduling;

import com.expressai.application.port.in.DeliverOwnerConversationAlertsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** One-minute cron coalescing pending customer-activity events into owner WhatsApp digests
 *  (see DeliverOwnerConversationAlertsService, spec 2026-09-01-owner-conversation-alerts). Same
 *  single-node caveat as {@link EmailReplyScheduler}: this does NOT coordinate across instances,
 *  and it sends WhatsApp messages to owners — a second replica means duplicate digests. Swap in
 *  ShedLock before raising {@code scale} above 1. */
@Component
public class OwnerAlertScheduler {

  private static final Logger log = LoggerFactory.getLogger(OwnerAlertScheduler.class);

  private final DeliverOwnerConversationAlertsUseCase deliver;

  public OwnerAlertScheduler(DeliverOwnerConversationAlertsUseCase deliver) {
    this.deliver = deliver;
  }

  @Scheduled(cron = "${expressai.owner-alerts.deliver-cron:0 * * * * *}")
  public void tick() {
    try {
      DeliverOwnerConversationAlertsUseCase.Result result = deliver.run();
      if (result.digestsSent() > 0 || result.digestsHeld() > 0 || result.digestsFailed() > 0
          || result.eventsExpired() > 0) {
        log.info("owner-alerts tick: bots={} sent={} held={} failed={} expired={}",
            result.botsVisited(), result.digestsSent(), result.digestsHeld(),
            result.digestsFailed(), result.eventsExpired());
      }
    } catch (RuntimeException ex) {
      log.error("owner-alerts tick failed", ex);
    }
  }
}
