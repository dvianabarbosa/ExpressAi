package com.expressai.application.service;

import com.expressai.application.port.in.CheckWabaSubscriptionsUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.domain.entity.Bot;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** See {@link CheckWabaSubscriptionsUseCase}. One {@code GET subscribed_apps} per distinct WABA,
 *  not per bot. Every finding is a WARNING naming the bots it affects, so the outage that used to
 *  be invisible (2026-10-22: CONNECTED, sends worked, {@code data: []}) is now a
 *  log line and, after the re-subscribe, healed. A read Graph refuses (100/33: the WABA is no
 *  longer shared with our system user) is reported and left alone — re-subscribing cannot fix
 *  that, the owner has to onboard again. */
@Service
public final class CheckWabaSubscriptionsService implements CheckWabaSubscriptionsUseCase {

  private static final Logger log =
      System.getLogger(CheckWabaSubscriptionsService.class.getName());

  private final BotRepository bots;
  private final WabaAppSubscriptionGateway subscription;

  private final ManagerNumber manager;
  private final ManagerLinks links;

  public CheckWabaSubscriptionsService(
      BotRepository bots, WabaAppSubscriptionGateway subscription, ManagerNumber manager,
      ManagerLinks links) {
    this.links = links;
    this.manager = manager;
    this.bots = Objects.requireNonNull(bots, "bots");
    this.subscription = Objects.requireNonNull(subscription, "subscription");
  }

  @Override
  public Result run() {
    Map<String, List<String>> botsByWaba = new LinkedHashMap<>();
    List<String> withoutWaba = new ArrayList<>();
    for (Bot bot : bots.findAllWhatsappConnected()) {
      String wabaId = bot.whatsappBusinessAccountId().orElse(null);
      if (wabaId == null) {
        withoutWaba.add(bot.id().value());
      } else {
        if (manager.matches(bot.whatsappPhoneNumberId().orElse(null))) links.retainWaba(wabaId);
        botsByWaba.computeIfAbsent(wabaId, k -> new ArrayList<>()).add(bot.id().value());
      }
    }
    for (String id : manager.subscriptions()) {
      botsByWaba.computeIfAbsent(id, k -> new ArrayList<>()).add("manager");
    }
    if (manager.available()) {
      links.managerWaba().ifPresent(id ->
          botsByWaba.computeIfAbsent(id, k -> new ArrayList<>()).add("manager"));
      if (!manager.wabaId().isBlank()) {
        botsByWaba.computeIfAbsent(manager.wabaId(), k -> new ArrayList<>()).add("manager");
      }
    }
    if (!withoutWaba.isEmpty()) {
      log.log(
          Level.WARNING,
          "[waba-subscription] connected bots without a WABA id, inbound cannot be verified: "
              + withoutWaba);
    }

    int resubscribed = 0;
    int failed = 0;
    for (Map.Entry<String, List<String>> entry : botsByWaba.entrySet()) {
      String wabaId = entry.getKey();
      List<String> affected = entry.getValue();
      try {
        if (subscription.isAppSubscribed(wabaId)) {
          continue;
        }
      } catch (RuntimeException ex) {
        failed++;
        log.log(
            Level.WARNING,
            "[waba-subscription] cannot read subscribed_apps of WABA " + wabaId + " (bots "
                + affected + "); the WABA may no longer be shared with us",
            ex);
        continue;
      }
      log.log(
          Level.WARNING,
          "[waba-subscription] app NOT subscribed to WABA " + wabaId + " (bots " + affected
              + "): no inbound webhooks; re-subscribing");
      try {
        subscription.subscribeApp(wabaId);
        resubscribed++;
      } catch (RuntimeException ex) {
        failed++;
        log.log(
            Level.WARNING,
            "[waba-subscription] re-subscribe to WABA " + wabaId + " failed (bots " + affected
                + ")",
            ex);
      }
    }
    return new Result(botsByWaba.size(), resubscribed, failed, withoutWaba.size());
  }
}
