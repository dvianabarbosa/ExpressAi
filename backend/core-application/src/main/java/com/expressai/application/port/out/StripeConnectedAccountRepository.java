package com.expressai.application.port.out;

import com.expressai.domain.entity.StripeConnectedAccount;
import com.expressai.domain.id.StripeAccountId;
import com.expressai.domain.id.UserId;
import java.util.Optional;

/**
 * Persistence port for the per-user Stripe Connect link. One row per user; replacing a link
 * (user re-connects after a deauthorization) is an {@code upsert} on {@link #save}.
 */
public interface StripeConnectedAccountRepository {

  Optional<StripeConnectedAccount> findByUserId(UserId userId);

  /** Used by the Connect webhook handler to resolve {@code account.application.deauthorized}
   *  events against the originating user without scanning. */
  Optional<StripeConnectedAccount> findByStripeAccountId(StripeAccountId stripeAccountId);

  StripeConnectedAccount save(StripeConnectedAccount account);
}
