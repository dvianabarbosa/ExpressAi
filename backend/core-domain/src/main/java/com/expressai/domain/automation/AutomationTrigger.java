package com.expressai.domain.automation;

/** How an automation fires. Drives which dispatch mechanism runs it once the framework owns
 *  behaviour (Phase 2+): the scheduler tick, a domain-event subscription, an LLM tool exposed
 *  during a conversation, or an inbound webhook. */
public enum AutomationTrigger {
  SCHEDULED,
  EVENT,
  MESSAGE_TOOL,
  WEBHOOK;
}
