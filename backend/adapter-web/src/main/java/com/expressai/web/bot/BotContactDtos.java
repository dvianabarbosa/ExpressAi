package com.expressai.web.bot;

import com.expressai.application.port.in.BotContactsUseCase;
import com.expressai.domain.entity.BotContact;
import java.time.Instant;
import java.util.List;

/** Wire records for {@link BotContactController} (spec 2026-09-09-muted-contacts §7). */
public final class BotContactDtos {

  private BotContactDtos() {}

  public record ContactResponse(
      String phone, String name, String source, boolean muted, Instant updatedAt) {
    public static ContactResponse from(BotContact c) {
      return new ContactResponse(
          c.phone().value(), c.name(), c.source().name(), c.muted(), c.updatedAt());
    }
  }

  public record DirectoryResponse(
      List<ContactResponse> contacts,
      boolean phoneContactsSync,
      Instant phoneContactsSyncedAt,
      boolean coexistence) {
    public static DirectoryResponse from(BotContactsUseCase.Directory d) {
      return new DirectoryResponse(
          d.contacts().stream().map(ContactResponse::from).toList(),
          d.phoneContactsSync(), d.phoneContactsSyncedAt(), d.coexistence());
    }
  }

  public record AddContactRequest(String phone, String name) {}

  /** Null fields mean "leave alone". */
  public record UpdateContactRequest(Boolean muted, String name) {}

  public record PhoneSyncRequest(Boolean enabled) {}

  public record PhoneSyncResponse(boolean enabled, boolean syncRequested, String syncRequestError) {
    public static PhoneSyncResponse from(BotContactsUseCase.PhoneSyncResult r) {
      return new PhoneSyncResponse(r.enabled(), r.syncRequested(), r.syncRequestError());
    }
  }
}
