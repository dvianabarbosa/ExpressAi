package com.expressai.domain.enums;

/** Lifecycle of an owner's request for a new automation: submitted (PENDING), then accepted by the
 *  platform (the developer builds it) or rejected. */
public enum AutomationRequestStatus {
  PENDING,
  ACCEPTED,
  REJECTED;
}
