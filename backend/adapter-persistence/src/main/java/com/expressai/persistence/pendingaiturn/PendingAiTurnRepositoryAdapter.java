package com.expressai.persistence.pendingaiturn;

import com.expressai.application.port.out.PendingAiTurnRepository;
import com.expressai.domain.entity.PendingAiTurn;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PendingAiTurnRepositoryAdapter implements PendingAiTurnRepository {

  private final JpaPendingAiTurnRepository jpa;

  public PendingAiTurnRepositoryAdapter(JpaPendingAiTurnRepository jpa) {
    this.jpa = jpa;
  }

  /** REQUIRES_NEW for the same reason the old media claim used it: ingest() is deliberately
   *  non-transactional (it makes LLM, S3 and WhatsApp calls), so this write needs a transaction
   *  of its own and must commit immediately rather than joining a caller's. */
  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void enqueue(
      ConversationId id, BotId botId, Instant now, Duration idle, Duration max) {
    jpa.enqueue(
        id.value(), botId.value(), now, (int) idle.toSeconds(), (int) max.toSeconds());
  }

  @Override
  @Transactional
  public List<PendingAiTurn> claimDue(Instant now, Duration reclaimAfter, int batch) {
    List<PendingAiTurnJpaEntity> rows =
        jpa.lockDue(now, (int) reclaimAfter.toSeconds(), batch);
    if (rows.isEmpty()) {
      return List.of();
    }
    jpa.markClaimed(rows.stream().map(PendingAiTurnJpaEntity::getConversationId).toList(), now);
    return rows.stream()
        .map(row -> new PendingAiTurn(
            ConversationId.of(row.getConversationId()),
            BotId.of(row.getBotId()),
            row.getRevision()))
        .toList();
  }

  @Override
  @Transactional
  public void completeIfUnchanged(ConversationId id, long revision) {
    jpa.deleteIfRevisionMatches(id.value(), revision);
  }
}
