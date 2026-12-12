package com.expressai.application.port.out;

import com.expressai.domain.entity.VoiceOrder;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.Optional;

/**
 * Persistence port for the voice-ordering idempotency ledger (see {@link VoiceOrder}'s class
 * javadoc for the two-phase reserve/complete design this exists to serve).
 */
public interface VoiceOrderRepository {

  /** Inserts a freshly {@link VoiceOrder#reserve reserved} row. Two concurrent requests racing on
   *  the same {@code clientOrderId} can both pass {@code PlaceVoiceOrderService}'s pre-check and
   *  race here on the unique constraint; the loser MUST throw (a {@code RuntimeException} —
   *  typically {@code org.springframework.dao.DataIntegrityViolationException} from a real
   *  adapter) rather than silently overwrite or return some other row. The service recovers by
   *  catching and re-reading via {@link #findByClientOrderId} in a fresh call — mirrors
   *  {@code VoiceCallRepository#save}'s contract exactly, including the same reason the
   *  implementation must not attempt that lookup itself inside the same failed insert's
   *  transaction (see {@code VoiceOrderRepositoryAdapter}). */
  VoiceOrder insert(VoiceOrder order);

  /** Persists a {@link VoiceOrder#complete completed} reservation, or removes an abandoned one —
   *  ordinary update/delete, no uniqueness race to recover from (the row already exists). */
  VoiceOrder update(VoiceOrder order);

  /** Releases a reservation that never completed (checkout refused, validation failed, or any
   *  other exception after the key was claimed) so a legitimate retry with the same
   *  {@code clientOrderId} is not permanently refused. No-op if unknown. */
  void delete(String clientOrderId);

  Optional<VoiceOrder> findByClientOrderId(String clientOrderId);

  /** The most recent order on {@code conversationId} carrying {@code orderFingerprint} and created
   *  at or after {@code notBefore}, if any.
   *
   *  <p>{@code clientOrderId} only ever catches a retry of <em>one</em> attempt. This catches the
   *  shape it structurally cannot: the agent concluded an order failed (its 120s payment poll ran
   *  out, or it reconnected mid-call), told the caller so, and re-placed the identical order under
   *  a brand-new key. Those two rows are one order, and on a system with no refund capability the
   *  second Stripe checkout has no recovery path — see {@code PlaceVoiceOrderService}. */
  Optional<VoiceOrder> findRecentDuplicate(
      ConversationId conversationId, String orderFingerprint, Instant notBefore);
}
