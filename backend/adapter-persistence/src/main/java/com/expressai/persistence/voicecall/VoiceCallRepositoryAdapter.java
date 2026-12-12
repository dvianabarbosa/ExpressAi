package com.expressai.persistence.voicecall;

import com.expressai.application.port.out.VoiceCallRepository;
import com.expressai.domain.entity.VoiceCall;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.VoiceCallId;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class VoiceCallRepositoryAdapter implements VoiceCallRepository {

  private final JpaVoiceCallRepository jpa;

  public VoiceCallRepositoryAdapter(JpaVoiceCallRepository jpa) {
    this.jpa = jpa;
  }

  /**
   * Inserts {@code call}. Runs in its own transaction ({@code REQUIRES_NEW}) so a duplicate
   * insert's rollback — a concurrent write-back racing on the {@code external_call_id} unique
   * constraint — does not poison an outer transaction, matching
   * {@code StripeWebhookEventRepositoryAdapter#recordReceived}'s isolation.
   *
   * <p>Deliberately does NOT catch the resulting {@code DataIntegrityViolationException} and
   * look up the winner's row here, unlike the Stripe adapter: once Postgres aborts a transaction
   * on a constraint violation, every further statement in that same transaction — including a
   * lookup query — fails with "current transaction is aborted" until it rolls back. The lookup has
   * to happen in a separate transaction, so it belongs to the caller
   * ({@code RecordVoiceCallService}), which re-reads by {@code externalCallId} only after this
   * method's {@code REQUIRES_NEW} transaction has actually rolled back and returned control.
   *
   * <p>Uses {@code saveAndFlush}, not {@code save}: {@code VoiceCallJpaEntity}'s id is
   * client-assigned (no {@code @GeneratedValue}), so a plain {@code save} only queues the insert
   * in the persistence context — Hibernate would not actually send it to Postgres, and so would
   * not surface the constraint violation, until the surrounding transaction commits, which
   * happens after this method has already returned.
   */
  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public VoiceCall save(VoiceCall call) {
    jpa.saveAndFlush(new VoiceCallJpaEntity(
        call.id().value(),
        call.externalCallId(),
        call.botId().value(),
        call.conversationId().value(),
        call.direction(),
        call.outcome(),
        call.startedAt(),
        call.endedAt().orElse(null),
        call.durationSeconds(),
        call.transcript().orElse(null),
        call.summary().orElse(null),
        call.createdAt(),
        call.paidBy().name()));
    return call;
  }

  @Override
  public Optional<VoiceCall> findByExternalCallId(String externalCallId) {
    return jpa.findByExternalCallId(externalCallId).map(VoiceCallRepositoryAdapter::toDomain);
  }

  private static VoiceCall toDomain(VoiceCallJpaEntity row) {
    return VoiceCall.rehydrate(
        VoiceCallId.of(row.getId()),
        BotId.of(row.getBotId()),
        ConversationId.of(row.getConversationId()),
        row.getExternalCallId(),
        row.getDirection(),
        row.getOutcome(),
        row.getStartedAt(),
        row.getEndedAt(),
        row.getDurationSeconds(),
        row.getTranscript(),
        row.getSummary(),
        row.getCreatedAt(),
        com.expressai.domain.enums.PaidBy.valueOf(row.getPaidBy()));
  }
}
