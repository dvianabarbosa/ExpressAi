package com.expressai.application.port.out;

import com.expressai.domain.entity.OneShotReminder;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.OneShotReminderId;
import java.time.Instant;
import java.util.List;

public interface OneShotReminderRepository {

  OneShotReminder save(OneShotReminder reminder);

  /** Removes a reminder outright. Used when a menu-dish reminder can no longer be honoured — the
   *  dish was dropped from the weekly menu before it fired — so it neither fires with stale content
   *  nor lingers as a never-due row. */
  void delete(OneShotReminderId id);

  /** Deletes every not-yet-fired reminder on one conversation, in one statement. Used by the
   *  admin-phone unlink to cancel the owner's own reminders with the rest of the admin context
   *  (spec 2026-09-05 v2): the sender fires by the thread's sticky kind, so an unfired one would
   *  otherwise still be delivered to a number that is no longer the owner's line. Idempotent. */
  void deletePendingByConversation(ConversationId conversationId);

  /** Pending one-shot reminders whose {@code fireAt} is at or before {@code asOf}. The scheduler
   *  calls this each tick. Implementations return chronological order so older reminders are
   *  delivered first when a backlog forms (e.g. after a restart). */
  List<OneShotReminder> findDue(Instant asOf);
}
