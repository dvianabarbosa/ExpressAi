package com.expressai.persistence.usage;

import com.expressai.application.port.out.AccountUsageRepository;
import com.expressai.domain.id.UserId;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class AccountUsageRepositoryAdapter implements AccountUsageRepository {

  private final JpaAccountUsageRepository jpa;

  public AccountUsageRepositoryAdapter(JpaAccountUsageRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public int currentUsage(UserId userId, String period) {
    return jpa.findById(new AccountUsageId(userId.value(), period))
        .map(AccountUsageCounterJpaEntity::getMessagesUsed)
        .orElse(0);
  }

  @Override
  @Transactional
  public void increment(UserId userId, String period) {
    jpa.incrementUsage(userId.value(), period);
  }
}
