package com.expressai.domain.enums;

/** Who the counterpart of a conversation is. OWNER_ADMIN threads are the bot owner's admin-agent
 *  chat: excluded from broadcasts, reminders, referral flows and metrics, and answered by the
 *  owner agent instead of the customer bot. */
public enum ConversationKind {
  CUSTOMER,
  OWNER_ADMIN;

  /** Null/unknown-tolerant parse: every pre-migration row is a customer thread. */
  public static ConversationKind fromString(String raw) {
    if (raw == null) {
      return CUSTOMER;
    }
    try {
      return valueOf(raw);
    } catch (IllegalArgumentException e) {
      return CUSTOMER;
    }
  }
}
