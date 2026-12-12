package com.expressai.domain.automation;

/** Taxonomy for grouping automations in the catalog and for governance/analytics. Orthogonal to a
 *  bot's capabilities: the category says <em>what kind</em> of thing an automation does, while a
 *  capability says <em>which bots</em> may use it. */
public enum AutomationCategory {
  MARKETING,
  PAYMENTS,
  OPERATIONS,
  ENGAGEMENT,
  CRM,
  SURVEYS;
}
