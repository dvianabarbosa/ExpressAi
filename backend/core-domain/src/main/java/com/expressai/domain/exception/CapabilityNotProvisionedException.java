package com.expressai.domain.exception;

import com.expressai.domain.id.BotId;

/** Raised when a capability-gated automation is configured on a bot that has not been provisioned
 *  with the required capability (e.g. enabling a referral campaign on a bot without
 *  {@code REFERRAL}). Capabilities are a platform/admin concern, so this maps to 403 Forbidden. */
public final class CapabilityNotProvisionedException extends RuntimeException {

  public CapabilityNotProvisionedException(BotId botId, String capability) {
    super("bot " + botId + " is not provisioned for capability '" + capability + "'");
  }
}
