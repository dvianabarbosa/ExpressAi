package com.expressai.application.policy;

import java.util.Optional;

/** Outcome of a guardrail check. {@code reason} is populated on denial. */
public record GuardrailResult(boolean allowed, String reason) {

  public static GuardrailResult allow() {
    return new GuardrailResult(true, null);
  }

  public static GuardrailResult deny(String reason) {
    return new GuardrailResult(false, reason);
  }

  public Optional<String> reasonOpt() {
    return Optional.ofNullable(reason);
  }
}
