package com.expressai.persistence.usage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaAccountUsageRepository
    extends JpaRepository<AccountUsageCounterJpaEntity, AccountUsageId> {

  /**
   * Atomic upsert-and-increment. Postgres {@code ON CONFLICT} makes the create-or-bump a single
   * statement, so concurrent inbound messages for the same account can't lose a count.
   */
  @Modifying
  @Query(
      value =
          "INSERT INTO account_usage_counters (user_id, period, messages_used) "
              + "VALUES (:userId, :period, 1) "
              + "ON CONFLICT (user_id, period) DO UPDATE "
              + "SET messages_used = account_usage_counters.messages_used + 1",
      nativeQuery = true)
  void incrementUsage(@Param("userId") String userId, @Param("period") String period);
}
