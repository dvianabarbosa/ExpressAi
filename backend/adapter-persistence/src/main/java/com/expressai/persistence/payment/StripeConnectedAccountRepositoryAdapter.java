package com.expressai.persistence.payment;

import com.expressai.application.port.out.StripeConnectedAccountRepository;
import com.expressai.domain.entity.StripeConnectedAccount;
import com.expressai.domain.id.StripeAccountId;
import com.expressai.domain.id.UserId;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class StripeConnectedAccountRepositoryAdapter implements StripeConnectedAccountRepository {

  private final JpaStripeConnectedAccountRepository accounts;

  public StripeConnectedAccountRepositoryAdapter(JpaStripeConnectedAccountRepository accounts) {
    this.accounts = accounts;
  }

  @Override
  public Optional<StripeConnectedAccount> findByUserId(UserId userId) {
    return accounts.findById(userId.value()).map(StripeConnectedAccountRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<StripeConnectedAccount> findByStripeAccountId(StripeAccountId stripeAccountId) {
    return accounts
        .findByStripeAccountId(stripeAccountId.value())
        .map(StripeConnectedAccountRepositoryAdapter::toDomain);
  }

  @Override
  public StripeConnectedAccount save(StripeConnectedAccount account) {
    StripeConnectedAccountJpaEntity row =
        accounts
            .findById(account.userId().value())
            .orElseGet(() -> new StripeConnectedAccountJpaEntity(account.userId().value()));
    row.setStripeAccountId(account.stripeAccountId().value());
    row.setScope(account.scope());
    row.setLivemode(account.livemode());
    row.setConnectedAt(account.connectedAt());
    row.setDeauthorizedAt(account.deauthorizedAt().orElse(null));
    accounts.save(row);
    return account;
  }

  private static StripeConnectedAccount toDomain(StripeConnectedAccountJpaEntity row) {
    return StripeConnectedAccount.rehydrate(
        UserId.of(row.getUserId()),
        StripeAccountId.of(row.getStripeAccountId()),
        row.getScope(),
        row.isLivemode(),
        row.getConnectedAt(),
        row.getDeauthorizedAt());
  }
}
