package com.expressai.domain.automation;

/** Whether an eligible bot's owner can install an automation themselves, or it is provisioned by
 *  the platform on request. {@link #ON_DEMAND} is how bespoke, single-bot automations are modelled:
 *  the platform writes the handler and grants a narrow capability, so it appears only for that bot.
 *  Such an automation can later be "promoted" to {@link #CATALOG} by broadening its capability. */
public enum AutomationAvailability {
  CATALOG,
  ON_DEMAND;
}
