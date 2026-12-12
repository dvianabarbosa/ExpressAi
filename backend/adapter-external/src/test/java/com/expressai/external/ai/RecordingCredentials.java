package com.expressai.external.ai;

import com.expressai.application.spend.AiCredential;
import com.expressai.application.spend.AiCredentials;
import com.expressai.application.spend.AiKeyUnavailableException;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.application.spend.SpendCapReachedException;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.PaidBy;
import java.util.ArrayList;
import java.util.List;

/** An {@link AiCredentials} for gateway tests that behaves like the real one: an attributed bot
 *  with an owner key gets it, an unattributed call gets the platform key, a failing key throws,
 *  and {@link #refuse} makes the allowance check throw. Records what the gateway asked for. */
public final class RecordingCredentials implements AiCredentials {

  public static final String PLATFORM_KEY = "sk-platform-test-key";
  public static final String OWNER_KEY = "sk-owner-test-key";

  public final List<String> resolved = new ArrayList<>();
  public final List<AiKeyFailureReason> failures = new ArrayList<>();
  public boolean refuse;
  public boolean ownerKeyFailing;
  private final boolean hasOwnerKey;

  private RecordingCredentials(boolean hasOwnerKey) {
    this.hasOwnerKey = hasOwnerKey;
  }

  /** Every bot has {@link #OWNER_KEY} for every provider. */
  public static RecordingCredentials withOwnerKey() {
    return new RecordingCredentials(true);
  }

  /** No owner keys: only the platform key exists. */
  public static RecordingCredentials platformOnly() {
    return new RecordingCredentials(false);
  }

  @Override
  public AiCredential resolve(AiProvider provider) {
    resolved.add("resolve:" + provider);
    return pick(provider, true);
  }

  @Override
  public AiCredential resolveContinuing(AiProvider provider) {
    resolved.add("continue:" + provider);
    return pick(provider, false);
  }

  private AiCredential pick(AiProvider provider, boolean admit) {
    if (hasOwnerKey && SpendAttribution.currentBotId().isPresent()) {
      if (ownerKeyFailing) {
        throw new AiKeyUnavailableException(provider);
      }
      return new AiCredential(OWNER_KEY, PaidBy.OWNER);
    }
    if (admit && refuse) {
      throw new SpendCapReachedException("b1");
    }
    return new AiCredential(PLATFORM_KEY, PaidBy.PLATFORM);
  }

  @Override
  public void markFailing(AiProvider provider, AiKeyFailureReason reason) {
    failures.add(reason);
    ownerKeyFailing = true;
  }
}
