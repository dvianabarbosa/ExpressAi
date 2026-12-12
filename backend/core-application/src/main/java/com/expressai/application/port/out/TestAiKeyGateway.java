package com.expressai.application.port.out;

import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiProvider;
import java.util.Objects;

/** Tests an owner's key with one call to its provider that costs nothing, before the key is
 *  saved (spec ai-provider-keys, design D6). The call is not metered and the key is never
 *  logged. */
public interface TestAiKeyGateway {

  Outcome test(AiProvider provider, String apiKey);

  /** OK: the provider accepts the key. REJECTED: it refuses it, for {@code reason}. UNREACHABLE:
   *  no verdict (timeout, 5xx, rate limit), so the owner is asked to try again. */
  record Outcome(Status status, AiKeyFailureReason reason) {

    public enum Status { OK, REJECTED, UNREACHABLE }

    public Outcome {
      Objects.requireNonNull(status, "status");
      if ((status == Status.REJECTED) != (reason != null)) {
        throw new IllegalArgumentException("a reason goes with REJECTED and nothing else");
      }
    }

    public static Outcome ok() {
      return new Outcome(Status.OK, null);
    }

    public static Outcome rejected(AiKeyFailureReason reason) {
      return new Outcome(Status.REJECTED, reason);
    }

    public static Outcome unreachable() {
      return new Outcome(Status.UNREACHABLE, null);
    }
  }
}
