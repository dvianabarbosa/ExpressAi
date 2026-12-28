package com.expressai.domain.enums;

/** Why a bubble exists when it is not simply something one side said to the other. A customer
 *  message and a reply to it have no origin at all. */
public enum MessageOrigin {
  /** A broadcast, announcement or reminder: counted apart from replies to customers. */
  BULK,
  /** Posted to an owner thread unprompted (report, alert, lever line). It answers nothing, so it
   *  must not close the owner's unanswered message. */
  PROACTIVE,
  /** The record of a finished voice call: the call is counted from {@code voice_calls}, so this
   *  bubble is not a reply. */
  CALL_LOG,
  /** The note a handoff writes into the thread. It is stored as a USER message but the customer
   *  did not type it, and only this mark (never the text) makes it a handoff. */
  HANDOFF,
  /** Owner reply destined only for the quoted website chat. */
  WEB_REPLY,
  /** A deletion confirmation typed directly on an owner surface, never transcribed. */
  DELETE_NAME
}
