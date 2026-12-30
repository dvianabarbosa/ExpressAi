package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BusinessProfile;
import com.expressai.domain.valuetype.PetLook;
import java.util.Objects;

/**
 * Provisions a new {@link Bot} owned by the given user, bound to a WhatsApp Business Cloud
 * API phone number that the operator has already registered in Meta Business Manager.
 *
 * <p>The {@code whatsappPhoneNumberId} comes from Meta's WABA admin (each phone has a stable
 * Graph API id). The optional {@code displayPhoneNumber} is the human-readable E.164 form
 * shown in the dashboard. Default {@link com.expressai.domain.entity.Integration} placeholders
 * for Google Calendar and Gmail are created disabled.
 */
public interface CreateBotUseCase {

  Bot create(Command command);

  /** Creates a draft bot (name/personality only, status {@code CREATED}, no WhatsApp number) with
   *  the same Google Calendar / Gmail integration placeholders. The number is attached later by
   *  {@link OnboardCoexistenceNumberUseCase} once the owner completes Embedded Signup. */
  Bot createDraft(DraftCommand command);

  /** {@code avatarPet} non-null makes the pet wearing that look the avatar, and then
   *  {@code avatarUrl} must be the dashboard's JPEG render of it (spec assistant-appearance). */
  record DraftCommand(
      UserId ownerId, String name, String personality, String avatarUrl,
      PetLook avatarPet, BusinessProfile profile, String language) {

    public DraftCommand(UserId ownerId, String name, String personality, String avatarUrl,
        PetLook avatarPet) {
      this(ownerId, name, personality, avatarUrl, avatarPet, null, null);
    }

    public DraftCommand {
      Objects.requireNonNull(ownerId, "ownerId");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(personality, "personality");
    }

    public DraftCommand(UserId ownerId, String name, String personality, String avatarUrl) {
      this(ownerId, name, personality, avatarUrl, null);
    }
  }

  record Command(
      UserId ownerId,
      String name,
      String personality,
      String avatarUrl,
      String whatsappPhoneNumberId,
      String displayPhoneNumber) {

    public Command {
      Objects.requireNonNull(ownerId, "ownerId");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(personality, "personality");
      Objects.requireNonNull(whatsappPhoneNumberId, "whatsappPhoneNumberId");
      if (whatsappPhoneNumberId.isBlank()) {
        throw new IllegalArgumentException("whatsappPhoneNumberId must not be blank");
      }
    }
  }
}
