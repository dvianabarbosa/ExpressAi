package com.expressai.domain.enums;

/** Why a provider refused an owner's key at call time (spec ai-provider-keys, V132). A fixed code
 *  stored in {@code account_ai_keys.failing_reason}; never the provider's own error text, which
 *  could echo the key. {@code AiKeyFailureReasonTest} pins the list. */
public enum AiKeyFailureReason {
  /** Revoked, mistyped or otherwise not a key the provider knows (401, or 400 on Gemini). */
  INVALID_KEY,
  /** The provider account is out of credit or quota. */
  NO_CREDIT,
  /** The key is valid but not allowed to make this call (403). */
  PERMISSION
}
