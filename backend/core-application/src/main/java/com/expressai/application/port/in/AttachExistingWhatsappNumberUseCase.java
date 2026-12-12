package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/**
 * Binds a bot to a number that is ALREADY on a WABA our platform token can operate — typically one
 * in ExpressAi's own portfolio, which Embedded Signup cannot onboard ("isn't a valid Business ID").
 * Operator-only at the web layer: the platform token sees every customer's WABA, so letting any
 * owner type ids would let them take over someone else's number.
 *
 * <p>The pair is checked against Meta ({@code GET /<waba-id>/phone_numbers}) before anything is
 * saved, the app is (re-)subscribed to the WABA so webhooks flow, and the bot goes CONNECTED with
 * Meta's display number. Coexistence follows Meta's {@code is_on_biz_app}. No {@code /register}:
 * the number is already live on Meta's side. Idempotent for the same number on the same bot.
 */
public interface AttachExistingWhatsappNumberUseCase {

  Bot attach(Command command);

  record Command(UserId ownerId, BotId botId, String wabaId, String phoneNumberId) {

    public Command {
      Objects.requireNonNull(ownerId, "ownerId");
      Objects.requireNonNull(botId, "botId");
      wabaId = requireDigits(wabaId, "wabaId");
      phoneNumberId = requireDigits(phoneNumberId, "phoneNumberId");
    }

    /** Graph ids are numeric; anything else is a paste of the wrong field (a phone number with a
     *  "+", a portfolio URL...), refused before it reaches Meta. */
    private static String requireDigits(String value, String field) {
      String v = value == null ? "" : value.trim();
      if (!v.matches("\\d{5,32}")) {
        throw new IllegalArgumentException(field + " must be a numeric Meta id");
      }
      return v;
    }
  }
}
