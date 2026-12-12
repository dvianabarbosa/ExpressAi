package com.expressai.application.service;

import com.expressai.domain.entity.Bot;
import java.time.Instant;

/** Which outbound sends go quiet during a vacation closure — stated once, here, rather than as an
 *  ad-hoc check in each scheduler.
 *
 *  <p>SUPPRESSED (proactive pushes; selling or prompting for something that cannot be delivered):
 *  {@code SendDailyRemindersService}, {@code RunDueAnnouncementSchedulesService},
 *  {@code SendWeeklyMealPlansService}.
 *
 *  <p>NOT suppressed (transactional; still true during a closure): appointment reminders — a
 *  booking after the return date is real; one-shot reminders — the customer asked for them; batch
 *  settling — pledges taken before the closure still need settling.
 *
 *  <p>Nothing is permanently disabled: every schedule resumes on the return date with no owner
 *  action, which is the point of doing this by date range instead of by hand. */
public final class VacationOutboundPolicy {

  private VacationOutboundPolicy() {}

  public static boolean suppressed(Bot bot, Instant now) {
    return bot.onVacationAt(now);
  }
}
