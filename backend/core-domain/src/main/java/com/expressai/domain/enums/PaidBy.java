package com.expressai.domain.enums;

/** Who paid for one metered provider call (spec ai-provider-keys, V132). Stored in
 *  {@code usage_events.paid_by} by name; {@code PaidByTest} pins the list. */
public enum PaidBy {
  /** The account's owner, with their own provider key. Never counts toward the allowance. */
  OWNER,
  /** ExpressAi, with a platform key. Counts toward the account's monthly platform allowance. */
  PLATFORM
}
