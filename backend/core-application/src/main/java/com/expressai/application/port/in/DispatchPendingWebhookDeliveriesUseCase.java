package com.expressai.application.port.in;

/** Scheduler-facing entry point: sends every due PENDING webhook delivery (signed POST), applying
 *  the per-delivery retry backoff and the per-endpoint auto-disable circuit breaker. */
public interface DispatchPendingWebhookDeliveriesUseCase {

  Result run();

  /** @param considered due deliveries picked up this tick; @param delivered got a 2xx;
   *  @param failed left for retry (or DEAD when attempts ran out). */
  record Result(int considered, int delivered, int failed) {}
}
