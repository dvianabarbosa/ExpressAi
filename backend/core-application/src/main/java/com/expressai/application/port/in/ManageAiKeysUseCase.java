package com.expressai.application.port.in;

import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;

/** The owner's own AI provider keys (spec ai-provider-keys): list, add or replace after a free
 *  test call, and remove. Nothing returned here ever contains a key. */
public interface ManageAiKeysUseCase {

  /** One row per provider, in {@link AiProvider} order; {@code NONE} when no key is saved. */
  List<AiKeyView> list(UserId userId);

  /** Tests the key with the provider and saves it as {@code ACTIVE}, clearing any failing mark.
   *  @throws com.expressai.application.spend.AiKeyRejectedException when the provider refuses it
   *  @throws com.expressai.application.spend.AiKeyTestUnavailableException when the provider
   *      cannot be reached; nothing is saved and the existing key stays */
  AiKeyView save(UserId userId, AiProvider provider, String apiKey);

  /** Removes the key; calls for that provider go back to the platform allowance. */
  void remove(UserId userId, AiProvider provider);

  /** {@code status} is {@code NONE}, {@code ACTIVE} or {@code FAILING}. */
  record AiKeyView(AiProvider provider, String status, String last4,
      AiKeyFailureReason failingReason, Instant verifiedAt) {}
}
