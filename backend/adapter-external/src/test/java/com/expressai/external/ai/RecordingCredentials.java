package com.expressai.external.ai;

import com.expressai.application.spend.AiCredential;
import com.expressai.application.spend.AiCredentials;
import com.expressai.application.spend.SpendCapReachedException;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.PaidBy;
import java.util.ArrayList;
import java.util.List;

/** An {@link AiCredentials} for gateway tests that behaves like the real one: every call gets the
 *  platform key, and {@link #refuse} makes the allowance check throw. Records what the gateway
 *  asked for. */
public final class RecordingCredentials implements AiCredentials {

  public static final String PLATFORM_KEY = "sk-platform-test-key";

  public final List<String> resolved = new ArrayList<>();
  public boolean refuse;

  private RecordingCredentials() {}

  /** Only the platform key exists. */
  public static RecordingCredentials platformOnly() {
    return new RecordingCredentials();
  }

  @Override
  public AiCredential resolve(AiProvider provider) {
    resolved.add("resolve:" + provider);
    if (refuse) {
      throw new SpendCapReachedException("b1");
    }
    return new AiCredential(PLATFORM_KEY, PaidBy.PLATFORM);
  }

  @Override
  public AiCredential resolveContinuing(AiProvider provider) {
    resolved.add("continue:" + provider);
    return new AiCredential(PLATFORM_KEY, PaidBy.PLATFORM);
  }
}
