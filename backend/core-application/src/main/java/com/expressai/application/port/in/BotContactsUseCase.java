package com.expressai.application.port.in;

import com.expressai.domain.entity.BotContact;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;

/** Settings → General → Contacts (spec 2026-09-09-muted-contacts §6–§8). Every call is
 *  authorised against the bot's owner. Muting/unmuting here applies the §3 rules to the
 *  number's existing thread immediately. */
public interface BotContactsUseCase {

  Directory list(UserId userId, BotId botId);

  /** Adds a MANUAL, muted row. {@code name} may be null. Rejects (400) a phone that is not
   *  E.164, the bot's own number and its live admin phone; conflicts (409) on a duplicate or
   *  when the bot already holds {@link BotContact#MAX_PER_BOT} rows. */
  BotContact add(UserId userId, BotId botId, String phone, String name);

  /** Null {@code muted} / {@code name} mean "leave alone". A blank name clears it. */
  BotContact update(UserId userId, BotId botId, String phone, Boolean muted, String name);

  /** Unmutes first (so a contact-paused thread resumes), then deletes. No-op when absent. */
  void delete(UserId userId, BotId botId, String phone);

  /** Flips the phone-agenda sync switch. Enabling requests Meta's one-shot full pull as a
   *  best effort: {@code syncRequested} false + {@code syncRequestError} tells the card the
   *  backlog could not be pulled while new/edited contacts will still arrive. */
  PhoneSyncResult setPhoneSync(UserId userId, BotId botId, boolean enabled);

  record Directory(
      List<BotContact> contacts,
      boolean phoneContactsSync,
      Instant phoneContactsSyncedAt,
      boolean coexistence) {}

  record PhoneSyncResult(boolean enabled, boolean syncRequested, String syncRequestError) {}
}
