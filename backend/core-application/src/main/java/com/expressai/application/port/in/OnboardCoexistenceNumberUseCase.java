package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/**
 * Server side of WhatsApp "Coexistence" onboarding (Embedded Signup for WhatsApp Business app
 * users). Given the {@code code} returned by Meta's FB.login callback plus the {@code wabaId} and
 * {@code phoneNumberId} from the embedded-signup session, it completes Meta's handshake (exchange
 * the code, subscribe our app to the WABA) and attaches the existing number to the owner's draft
 * bot in coexistence mode — the bot now answers via the Cloud API while the owner keeps using the
 * WhatsApp Business app on the same number.
 *
 * <p>Crucially it does <em>not</em> call {@code POST /<phone-number-id>/register} with a 2FA PIN:
 * coexistence numbers are registered for the Cloud API by the embedded-signup device-link, and the
 * PIN-based register would take the number over and break the phone app.
 *
 * <p>Idempotent on {@code phoneNumberId}: re-running for a number already attached to the same bot
 * is a no-op (the single-use code would be expired on a retry), and a number already bound to a
 * different bot is rejected.
 */
public interface OnboardCoexistenceNumberUseCase {

  Bot onboard(Command command);

  record Command(UserId ownerId, BotId botId, String code, String wabaId, String phoneNumberId) {

    public Command {
      Objects.requireNonNull(ownerId, "ownerId");
      Objects.requireNonNull(botId, "botId");
      requireNonBlank(code, "code");
      requireNonBlank(wabaId, "wabaId");
      requireNonBlank(phoneNumberId, "phoneNumberId");
    }

    private static void requireNonBlank(String value, String field) {
      if (value == null || value.isBlank()) {
        throw new IllegalArgumentException(field + " must not be blank");
      }
    }
  }
}
