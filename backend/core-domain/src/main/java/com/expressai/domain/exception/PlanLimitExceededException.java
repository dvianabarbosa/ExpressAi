package com.expressai.domain.exception;

import com.expressai.domain.enums.Plan;
import com.expressai.domain.id.UserId;

/**
 * Thrown when an account action would exceed its {@link Plan}'s hard limit — for example, creating
 * more bots than the tier allows. Carries enough context for the web layer to build an upgrade
 * prompt.
 */
public final class PlanLimitExceededException extends RuntimeException {

  private final transient UserId userId;
  private final Plan plan;
  private final int current;
  private final int limit;

  public PlanLimitExceededException(UserId userId, Plan plan, int current, int limit) {
    super(
        "account "
            + userId.value()
            + " on plan "
            + plan
            + " exceeded its limit: "
            + current
            + "/"
            + limit);
    this.userId = userId;
    this.plan = plan;
    this.current = current;
    this.limit = limit;
  }

  public UserId userId() {
    return userId;
  }

  public Plan plan() {
    return plan;
  }

  public int current() {
    return current;
  }

  public int limit() {
    return limit;
  }
}
