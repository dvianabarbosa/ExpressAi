package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;

/** Owner-facing configuration for the bot's batch pre-order feature: whether it's on, and the
 *  minimum pledged rations that open the kitchen for a delivery day. The pledge day boundary and
 *  settle time reuse the bot's same-day order cutoff (see {@link ConfigureOrderCutoffUseCase}), so
 *  enabling batch pre-orders without an order cutoff leaves nothing to settle the day.
 *
 *  <p>Pay-first fields ({@code prepayEnabled}, {@code prepayPriceMinor},
 *  {@code checkoutPaymentMethods}) are nullable: null leaves the bot's stored value untouched, so
 *  clients that predate the feature keep working. */
public interface ConfigureBatchPreorderUseCase {

  Bot configure(Command command);

  record Command(
      UserId requesterId,
      BotId botId,
      boolean enabled,
      Integer minRations,
      Boolean prepayEnabled,
      Long prepayPriceMinor,
      Long prepayDeliveryFeeMinor,
      List<String> checkoutPaymentMethods) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }

    /** Back-compat constructor: classic batch config only, prepay settings untouched. */
    public Command(UserId requesterId, BotId botId, boolean enabled, Integer minRations) {
      this(requesterId, botId, enabled, minRations, null, null, null, null);
    }
  }
}
