package com.expressai.application.port.in;

/** Verifies that our app is still subscribed to every WABA that has a connected bot, and
 *  re-subscribes where it is not. Meta sends a WABA's webhooks only to subscribed apps, and
 *  nothing else notices when the subscription is gone: the bot stays CONNECTED and sending keeps
 *  working while inbound is silently dropped. Driven by the subscription health-check scheduler. */
public interface CheckWabaSubscriptionsUseCase {

  Result run();

  /** {@code missingWaba} counts connected bots with no WABA id, which cannot be checked. */
  record Result(int checked, int resubscribed, int failed, int missingWaba) {}
}
