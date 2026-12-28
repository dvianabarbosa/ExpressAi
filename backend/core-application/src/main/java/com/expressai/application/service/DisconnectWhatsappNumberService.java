package com.expressai.application.service;

import com.expressai.application.port.in.DisconnectWhatsappNumberUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class DisconnectWhatsappNumberService implements DisconnectWhatsappNumberUseCase {

  private static final Logger log =
      System.getLogger(DisconnectWhatsappNumberService.class.getName());

  private final BotRepository bots;
  private final WabaAppSubscriptionGateway subscription;
  private final Clock clock;

  private final ManagerNumber manager;
  private final ManagerLinks links;

  public DisconnectWhatsappNumberService(
      BotRepository bots, WabaAppSubscriptionGateway subscription, Clock clock, ManagerNumber manager,
      ManagerLinks links) {
    this.links = links;
    this.manager = manager;
    this.bots = Objects.requireNonNull(bots, "bots");
    this.subscription = Objects.requireNonNull(subscription, "subscription");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Bot disconnect(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.ownerId());

    // Capture the WABA before we clear the binding — we need it to unsubscribe on Meta's side.
    String wabaId = bot.whatsappBusinessAccountId().orElse(null);

    boolean shared = manager.matches(bot.whatsappPhoneNumberId().orElse(null));
    if (shared) links.retainWaba(wabaId);
    Instant now = clock.now();
    boolean changed = bot.disconnectWhatsapp(now);
    if (!changed) {
      // Already not connected — nothing to unsubscribe or persist.
      return bot;
    }

    // A WABA can hold several numbers, and the subscription is per WABA: unsubscribing while
    // another bot still uses the account would silently cut that bot's inbound too.
    if (wabaId != null && !wabaId.isBlank() && (shared
        || manager.subscriptions().contains(wabaId)
        || (manager.available() && (wabaId.equals(manager.wabaId())
            || links.managerWaba().map(wabaId::equals).orElse(manager.wabaId().isBlank())))
        || stillUsedByAnotherBot(wabaId, bot))) {
      log.log(
          Level.INFO,
          "[disconnect] WABA " + wabaId + " still in use; keeping app subscription");
      wabaId = null;
    }

    // Best-effort Meta teardown: a Graph failure must not strand the bot in a half-connected state.
    // The local binding is already cleared, so even if this fails inbound webhooks no longer resolve
    // to the bot; the operator can retry disconnect (idempotent) or remove the app in Meta directly.
    if (wabaId != null && !wabaId.isBlank()) {
      try {
        subscription.unsubscribeApp(wabaId);
      } catch (RuntimeException ex) {
        log.log(
            Level.WARNING,
            "[disconnect] failed to unsubscribe app from WABA "
                + wabaId
                + " for bot "
                + bot.id().value()
                + "; local binding cleared anyway",
            ex);
      }
    }

    return bots.save(bot);
  }

  private boolean stillUsedByAnotherBot(String wabaId, Bot leaving) {
    return bots.findByWhatsappBusinessAccountId(wabaId).stream()
        .anyMatch(other -> !other.id().equals(leaving.id()));
  }
}
