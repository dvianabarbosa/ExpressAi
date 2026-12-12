package com.expressai.persistence.usage;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/** Composite key for {@link AccountUsageCounterJpaEntity}: an account and a billing period. */
@Embeddable
public class AccountUsageId implements Serializable {

  @Column(name = "user_id", nullable = false, updatable = false)
  private String userId;

  @Column(name = "period", nullable = false, updatable = false, length = 7)
  private String period;

  protected AccountUsageId() {}

  public AccountUsageId(String userId, String period) {
    this.userId = userId;
    this.period = period;
  }

  public String getUserId() {
    return userId;
  }

  public String getPeriod() {
    return period;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof AccountUsageId that)) {
      return false;
    }
    return Objects.equals(userId, that.userId) && Objects.equals(period, that.period);
  }

  @Override
  public int hashCode() {
    return Objects.hash(userId, period);
  }
}
