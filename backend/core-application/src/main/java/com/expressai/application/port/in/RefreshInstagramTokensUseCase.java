package com.expressai.application.port.in;

/** Keeps every connected bot's long-lived Instagram token fresh (60-day tokens, refreshed when
 *  they enter the expiry window). Driven by the token-refresh scheduler. */
public interface RefreshInstagramTokensUseCase {

  Result run();

  record Result(int considered, int refreshed, int failed) {}
}
