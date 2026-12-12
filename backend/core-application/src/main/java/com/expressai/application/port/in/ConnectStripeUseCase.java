package com.expressai.application.port.in;

import com.expressai.domain.id.UserId;
import java.util.Optional;

/**
 * Drives the Stripe Connect OAuth handshake for an operator. The flow is two-legged:
 * {@link #start} returns the authorize URL the operator should visit; Stripe redirects back to
 * our callback with a {@code code} + {@code state}, which the controller hands to
 * {@link #complete}.
 */
public interface ConnectStripeUseCase {

  /** Starts the Connect flow. The controller supplies {@code redirectUri} (sourced from
   *  {@code expressai.stripe.oauth-redirect-url}); the use case mints a CSRF-bound state token
   *  and asks the gateway to build the Stripe authorize URL. */
  StartResult start(UserId userId, String redirectUri);

  /**
   * Finishes the Connect flow on callback. Exchanges the OAuth code, persists the connected
   * account. Returns empty when the state token is malformed or doesn't match the supplied user,
   * which the controller surfaces as a redirect back to the dashboard rather than an error.
   */
  Optional<CompleteResult> complete(UserId userId, String code, String state);

  /**
   * Operator-initiated disconnect: marks the Connect link deauthorized locally so subsequent
   * payment attempts fail closed and the UI shows the "disconnected" state. Idempotent — no-op
   * when there's no link or it's already deauthorized. Does not call Stripe's deauthorize API;
   * the operator can additionally revoke from the Stripe dashboard, and the
   * {@code account.application.deauthorized} webhook converges the state either way.
   */
  void disconnect(UserId userId);

  record StartResult(String authorizeUrl, String state) {}

  record CompleteResult(String stripeAccountId, boolean livemode) {}
}
