package com.expressai.scheduling;

import com.expressai.application.port.in.RunDueAnnouncementSchedulesUseCase;
import com.expressai.application.port.in.SendAppointmentRemindersUseCase;
import com.expressai.application.port.in.SendDailyRemindersUseCase;
import com.expressai.application.port.in.SendOneShotRemindersUseCase;
import com.expressai.application.port.in.SendWeeklyMealPlansUseCase;
import com.expressai.application.port.in.SettleDailyBatchesUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Cron driver for the proactive reminder flows. The daily/appointment/batch/announcement/meal
 *  use cases fire every 15 minutes on one timeline; each internally decides which work is due
 *  and short-circuits the rest. One-shot reminders run on their own minute tick (see
 *  {@link #oneShotTick}) because their promised time is exact. Errors in one don't block the
 *  others.
 *
 *  <p>Single-node correctness: this scheduler does NOT coordinate across instances. If the
 *  backend is ever run in &gt;1 replica, swap in ShedLock (or move scheduling out-of-process). */
@Component
public class DailyReminderScheduler {

  private static final Logger log = LoggerFactory.getLogger(DailyReminderScheduler.class);

  private final SendDailyRemindersUseCase sendDailyReminders;
  private final SendOneShotRemindersUseCase sendOneShotReminders;
  private final SendAppointmentRemindersUseCase sendAppointmentReminders;
  private final SettleDailyBatchesUseCase settleDailyBatches;
  private final RunDueAnnouncementSchedulesUseCase runAnnouncementSchedules;
  private final SendWeeklyMealPlansUseCase sendWeeklyMealPlans;

  public DailyReminderScheduler(
      SendDailyRemindersUseCase sendDailyReminders,
      SendOneShotRemindersUseCase sendOneShotReminders,
      SendAppointmentRemindersUseCase sendAppointmentReminders,
      SettleDailyBatchesUseCase settleDailyBatches,
      RunDueAnnouncementSchedulesUseCase runAnnouncementSchedules,
      SendWeeklyMealPlansUseCase sendWeeklyMealPlans) {
    this.sendDailyReminders = sendDailyReminders;
    this.sendOneShotReminders = sendOneShotReminders;
    this.sendAppointmentReminders = sendAppointmentReminders;
    this.settleDailyBatches = settleDailyBatches;
    this.runAnnouncementSchedules = runAnnouncementSchedules;
    this.sendWeeklyMealPlans = sendWeeklyMealPlans;
  }

  @Scheduled(cron = "${expressai.daily-reminder.cron:0 */15 * * * *}")
  public void tick() {
    runDaily();
    runAppointmentReminders();
    runBatchSettle();
    runAnnouncementSchedules();
    runWeeklyMealPlans();
  }

  private void runDaily() {
    try {
      SendDailyRemindersUseCase.Result result = sendDailyReminders.run();
      if (result.messagesSent() > 0) {
        log.info("daily-reminder tick: bots={} messages={}",
            result.botsConsidered(), result.messagesSent());
      }
    } catch (RuntimeException ex) {
      log.error("daily-reminder tick failed", ex);
    }
  }

  /** One-shot reminders get their own minute tick: "recuérdame en 5 minutos" on the 15-minute
   *  cadence could arrive 14 minutes late, which reads as "never" to the owner waiting for it
   *  (prod, 2026-09-02). findDue is one indexed query, so the extra ticks cost nothing. */
  @Scheduled(cron = "${expressai.one-shot-reminder.cron:0 * * * * *}")
  public void oneShotTick() {
    runOneShot();
  }

  private void runOneShot() {
    try {
      SendOneShotRemindersUseCase.Result result = sendOneShotReminders.run();
      if (result.messagesSent() > 0) {
        log.info("one-shot-reminder tick: considered={} messages={}",
            result.considered(), result.messagesSent());
      }
    } catch (RuntimeException ex) {
      log.error("one-shot-reminder tick failed", ex);
    }
  }

  private void runAppointmentReminders() {
    try {
      SendAppointmentRemindersUseCase.Result result = sendAppointmentReminders.run();
      if (result.messagesSent() > 0) {
        log.info("appointment-reminder tick: considered={} messages={}",
            result.considered(), result.messagesSent());
      }
    } catch (RuntimeException ex) {
      log.error("appointment-reminder tick failed", ex);
    }
  }

  private void runBatchSettle() {
    try {
      SettleDailyBatchesUseCase.Result result = settleDailyBatches.run();
      if (result.batchesSettled() > 0) {
        log.info("batch-settle tick: bots={} settled={} notifications={}",
            result.botsConsidered(), result.batchesSettled(), result.notificationsSent());
      }
    } catch (RuntimeException ex) {
      log.error("batch-settle tick failed", ex);
    }
  }

  private void runAnnouncementSchedules() {
    try {
      RunDueAnnouncementSchedulesUseCase.Result result = runAnnouncementSchedules.run();
      if (result.schedulesRun() > 0) {
        log.info("scheduled-announcement tick: considered={} run={} messages={}",
            result.schedulesConsidered(), result.schedulesRun(), result.messagesSent());
      }
    } catch (RuntimeException ex) {
      log.error("scheduled-announcement tick failed", ex);
    }
  }

  private void runWeeklyMealPlans() {
    try {
      SendWeeklyMealPlansUseCase.Result result = sendWeeklyMealPlans.run();
      if (result.messagesSent() > 0) {
        log.info("meal-plan tick: bots={} messages={}",
            result.botsConsidered(), result.messagesSent());
      }
    } catch (RuntimeException ex) {
      log.error("meal-plan tick failed", ex);
    }
  }
}
