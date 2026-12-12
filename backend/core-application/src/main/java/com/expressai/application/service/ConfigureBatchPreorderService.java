package com.expressai.application.service;

import com.expressai.application.catalog.BotCatalogProducts;
import com.expressai.application.port.in.ConfigureBatchPreorderUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ConfigureBatchPreorderService implements ConfigureBatchPreorderUseCase {

  private final BotRepository bots;
  private final BotCatalogProducts catalogProducts;
  private final Clock clock;

  public ConfigureBatchPreorderService(
      BotRepository bots, BotCatalogProducts catalogProducts, Clock clock) {
    this.bots = Objects.requireNonNull(bots);
    this.catalogProducts = Objects.requireNonNull(catalogProducts);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public Bot configure(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    // Ordering-mode guard: batch pre-order (pledge toward a daily minimum) and à-la-carte catalog
    // checkout are mutually exclusive — enabling batch on a bot whose menu is catalog products
    // would silently break checkout (create_order_checkout is refused under batch) and flip the
    // bot into pledge mode. Block it with a readable 409 instead. Disabling is always allowed and
    // never calls Meta. This guard must not fail open: productsForStrict bypasses the cache's
    // swallow-on-failure behaviour, so a Meta outage surfaces as a MetaCatalogException (502)
    // rather than silently letting the owner enable batch on a bot that still has products.
    if (command.enabled() && !catalogProducts.productsForStrict(command.botId()).isEmpty()) {
      throw new IllegalStateException(
          "Batch pre-order can't be enabled while à-la-carte catalog products exist — the two are "
              + "different ordering modes. Remove the catalog products first, or keep à-la-carte "
              + "ordering.");
    }
    bot.configureBatchPreorder(command.enabled(), command.minRations(), clock.now());
    if (command.prepayEnabled() != null) {
      bot.configureBatchPrepay(
          command.prepayEnabled(), command.prepayPriceMinor(),
          command.prepayDeliveryFeeMinor(), clock.now());
    }
    if (command.checkoutPaymentMethods() != null) {
      bot.setCheckoutPaymentMethods(command.checkoutPaymentMethods(), clock.now());
    }
    return bots.save(bot);
  }
}
