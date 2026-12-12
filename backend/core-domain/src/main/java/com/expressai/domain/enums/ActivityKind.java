package com.expressai.domain.enums;

/** The closed set of things that can happen on an assistant's channels (openspec change
 *  assistant-supervisor, spec activity-journal). Names are the values the
 *  {@code assistant_activity} view emits. */
public enum ActivityKind {
  CUSTOMER_MESSAGE,
  ASSISTANT_REPLY,
  OWNER_REPLY,
  BULK_SEND,
  NEW_CUSTOMER,
  RETURNING_CUSTOMER,
  HANDOFF,
  /** Computed at query time, never stored. */
  UNANSWERED_CUSTOMER,
  VOICE_CALL,
  PAID_ORDER,
  SUPERVISOR_ACTION
}
