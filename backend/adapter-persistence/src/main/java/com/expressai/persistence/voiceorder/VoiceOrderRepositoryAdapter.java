package com.expressai.persistence.voiceorder;

import com.expressai.application.port.out.VoiceOrderRepository;
import com.expressai.domain.entity.VoiceOrder;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.VoiceOrderId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class VoiceOrderRepositoryAdapter implements VoiceOrderRepository {

  private final JpaVoiceOrderRepository jpa;

  public VoiceOrderRepositoryAdapter(JpaVoiceOrderRepository jpa) {
    this.jpa = jpa;
  }

  /**
   * Inserts the reservation. Runs in its own transaction ({@code REQUIRES_NEW}) so a duplicate
   * insert's rollback — a concurrent claim racing on the {@code client_order_id} unique
   * constraint — does not poison an outer transaction, matching
   * {@code VoiceCallRepositoryAdapter#save}'s isolation.
   *
   * <p>Deliberately does NOT catch the resulting {@code DataIntegrityViolationException} and look
   * up the winner's row here: once Postgres aborts a transaction on a constraint violation, every
   * further statement in that same transaction — including a lookup query — fails with "current
   * transaction is aborted" until it rolls back. The lookup has to happen in a separate
   * transaction, so it belongs to the caller ({@code PlaceVoiceOrderService}), which re-reads by
   * {@code clientOrderId} only after this method's {@code REQUIRES_NEW} transaction has actually
   * rolled back and returned control.
   *
   * <p>Uses {@code saveAndFlush}, not {@code save}: the id is client-assigned (no
   * {@code @GeneratedValue}), so a plain {@code save} only queues the insert in the persistence
   * context — Hibernate would not actually send it to Postgres, and so would not surface the
   * constraint violation, until the surrounding transaction commits, which happens after this
   * method has already returned.
   */
  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public VoiceOrder insert(VoiceOrder order) {
    jpa.saveAndFlush(toEntity(order));
    return order;
  }

  @Override
  public VoiceOrder update(VoiceOrder order) {
    jpa.save(toEntity(order));
    return order;
  }

  @Override
  public void delete(String clientOrderId) {
    jpa.deleteByClientOrderId(clientOrderId);
  }

  @Override
  public Optional<VoiceOrder> findByClientOrderId(String clientOrderId) {
    return jpa.findByClientOrderId(clientOrderId).map(VoiceOrderRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<VoiceOrder> findRecentDuplicate(
      ConversationId conversationId, String orderFingerprint, Instant notBefore) {
    List<VoiceOrderJpaEntity> rows = jpa
        .findByConversationIdAndOrderFingerprintAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
            conversationId.value(), orderFingerprint, notBefore, Limit.of(1));
    return rows.stream().findFirst().map(VoiceOrderRepositoryAdapter::toDomain);
  }

  private static VoiceOrderJpaEntity toEntity(VoiceOrder order) {
    return new VoiceOrderJpaEntity(
        order.id().value(),
        order.clientOrderId(),
        order.conversationId().value(),
        order.orderFingerprint().orElse(null),
        order.paymentId().orElse(null),
        order.itemCount().orElse(null),
        order.totalMinor().orElse(null),
        order.currency().orElse(null),
        order.sentToWhatsapp().orElse(null),
        order.createdAt(),
        order.completedAt().orElse(null));
  }

  private static VoiceOrder toDomain(VoiceOrderJpaEntity row) {
    VoiceOrder order = VoiceOrder.rehydrate(
        VoiceOrderId.of(row.getId()),
        row.getClientOrderId(),
        ConversationId.of(row.getConversationId()),
        row.getPaymentId(),
        row.getItemCount(),
        row.getTotalMinor(),
        row.getCurrency(),
        row.getSentToWhatsapp(),
        row.getCreatedAt(),
        row.getCompletedAt());
    order.setOrderFingerprint(row.getOrderFingerprint());
    return order;
  }
}
