package com.expressai.web.bot;

import com.expressai.application.port.in.BotContactsUseCase;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.bot.BotContactDtos.AddContactRequest;
import com.expressai.web.bot.BotContactDtos.ContactResponse;
import com.expressai.web.bot.BotContactDtos.DirectoryResponse;
import com.expressai.web.bot.BotContactDtos.PhoneSyncRequest;
import com.expressai.web.bot.BotContactDtos.PhoneSyncResponse;
import com.expressai.web.bot.BotContactDtos.UpdateContactRequest;
import com.expressai.web.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Settings → General → Contacts (spec 2026-09-09-muted-contacts §7). Ownership is checked in
 *  the use case ({@code Bot.assertOwnedBy} → 403). Bad phones and unknown rows are 400
 *  ({@code IllegalArgumentException}), duplicates and the cap 409 ({@code IllegalStateException}),
 *  both through {@code RestExceptionHandler}. The phone path segment is the E.164 value
 *  including its leading {@code +} (URL-encode it as {@code %2B} from the browser). */
@RestController
@RequestMapping("/api/bots/{botId}/contacts")
public class BotContactController {

  private final BotContactsUseCase contacts;

  public BotContactController(BotContactsUseCase contacts) {
    this.contacts = contacts;
  }

  @GetMapping
  public DirectoryResponse list(@CurrentUser UserId userId, @PathVariable String botId) {
    return DirectoryResponse.from(contacts.list(userId, BotId.of(botId)));
  }

  @PostMapping
  public ResponseEntity<ContactResponse> add(
      @CurrentUser UserId userId, @PathVariable String botId,
      @RequestBody AddContactRequest request) {
    if (request == null || request.phone() == null || request.phone().isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "phone is required");
    }
    return ResponseEntity.status(HttpStatus.CREATED).body(ContactResponse.from(
        contacts.add(userId, BotId.of(botId), request.phone().trim(), request.name())));
  }

  @PatchMapping("/{phone}")
  public ContactResponse update(
      @CurrentUser UserId userId, @PathVariable String botId, @PathVariable String phone,
      @RequestBody UpdateContactRequest request) {
    UpdateContactRequest body = request == null ? new UpdateContactRequest(null, null) : request;
    return ContactResponse.from(
        contacts.update(userId, BotId.of(botId), phone, body.muted(), body.name()));
  }

  @DeleteMapping("/{phone}")
  public ResponseEntity<Void> delete(
      @CurrentUser UserId userId, @PathVariable String botId, @PathVariable String phone) {
    contacts.delete(userId, BotId.of(botId), phone);
    return ResponseEntity.noContent().build();
  }

  @PutMapping("/phone-sync")
  public PhoneSyncResponse phoneSync(
      @CurrentUser UserId userId, @PathVariable String botId,
      @RequestBody PhoneSyncRequest request) {
    if (request == null || request.enabled() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "enabled is required");
    }
    return PhoneSyncResponse.from(
        contacts.setPhoneSync(userId, BotId.of(botId), request.enabled()));
  }
}
