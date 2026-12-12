package com.expressai.domain.enums;

/** Whether an owner's provider key works (spec ai-provider-keys, V132). Stored in
 *  {@code account_ai_keys.status} by name; {@code AiKeyStatusTest} pins the list. */
public enum AiKeyStatus {
  ACTIVE,
  /** The provider refused the key at call time (revoked, invalid, out of credit). Never falls
   *  back to a platform key. */
  FAILING
}
