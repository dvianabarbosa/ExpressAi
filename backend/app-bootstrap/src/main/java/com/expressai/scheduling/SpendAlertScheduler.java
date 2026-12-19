package com.expressai.scheduling;

import com.expressai.application.spend.AiKeyRemovalNoticeService;
import com.expressai.application.spend.SpendAlertService;
import com.expressai.application.spend.SpendBudgetService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Operator spend alerts (spec 2026-09-25-account-spend-monitor §6): the hourly threshold check
 *  and the 08:00 Madrid digest. Single-node like every scheduler here — a second replica would
 *  double the digest (threshold alerts are guarded by the spend_alerts claim). */
@Component
public class SpendAlertScheduler {

  private static final Logger log = LoggerFactory.getLogger(SpendAlertScheduler.class);

  private final SpendAlertService alerts;
  private final SpendBudgetService budgets;
  private final AiKeyRemovalNoticeService keyRemovals;

  public SpendAlertScheduler(SpendAlertService alerts, SpendBudgetService budgets,
      AiKeyRemovalNoticeService keyRemovals) {
    this.alerts = alerts;
    this.budgets = budgets;
    this.keyRemovals = keyRemovals;
  }

  /** Once at startup: owners waiting for the "your AI key was deleted" email while platform mail
   *  is off. */
  @EventListener(ApplicationReadyEvent.class)
  public void warnAboutUnsentKeyRemovals() {
    try {
      keyRemovals.warnIfUndeliverable();
    } catch (RuntimeException ex) {
      log.error("AI key removal notice check failed", ex);
    }
  }

  /** Owner spend-cap emails at 80 % and 100 % (spec 2026-10-06-spend-cap), each once a month,
   *  and the one-off "your AI key was deleted" emails. Every 10 minutes so an owner whose bot
   *  just went quiet hears why soon. */
  @Scheduled(cron = "${expressai.spend.cap-notify-cron:0 */10 * * * *}")
  public void notifyCappedOwners() {
    try {
      int sent = budgets.notifyOwners();
      if (sent > 0) {
        log.info("spend cap: {} owner email(s) sent", sent);
      }
    } catch (RuntimeException ex) {
      log.error("spend cap owner notification failed", ex);
    }
    try {
      int sent = keyRemovals.notifyPending();
      if (sent > 0) {
        log.info("ai keys: {} removal email(s) sent", sent);
      }
    } catch (RuntimeException ex) {
      log.error("AI key removal notification failed", ex);
    }
  }

  @Scheduled(cron = "${expressai.spend.alerts.check-cron:0 5 * * * *}")
  public void checkThresholds() {
    try {
      int sent = alerts.checkThresholds();
      if (sent > 0) {
        log.info("spend alerts: {} threshold alert(s) sent", sent);
      }
    } catch (RuntimeException ex) {
      log.error("spend threshold check failed", ex);
    }
  }

  @Scheduled(cron = "${expressai.spend.alerts.digest-cron:0 0 8 * * *}",
      zone = "${expressai.spend.zone:Europe/Madrid}")
  public void digest() {
    try {
      alerts.sendDigest();
    } catch (RuntimeException ex) {
      log.error("spend digest failed", ex);
    }
  }
}
