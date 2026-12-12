package com.expressai.application.port.in;

import java.util.List;

/** The {@code smb_app_state_sync} webhook (spec 2026-09-09-muted-contacts §5): the phone's
 *  address book, streamed as add (new OR edited) / remove entries. Applied only when the bot's
 *  {@code phoneContactsSync} switch is on; every entry independently; never throws. */
public interface SyncPhoneContactsUseCase {

  Result apply(Command command);

  record Command(String phoneNumberId, List<ContactChange> changes) {}

  /** {@code phoneNumber} as Meta sends it (bare digits); names are null on REMOVE. */
  record ContactChange(String phoneNumber, String fullName, String firstName, Action action) {}

  enum Action { ADD, REMOVE }

  record Result(int applied, int skipped) {}
}
