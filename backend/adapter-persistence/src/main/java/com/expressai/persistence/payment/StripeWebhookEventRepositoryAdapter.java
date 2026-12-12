package com.expressai.persistence.payment;

import com.expressai.application.port.out.StripeWebhookEventRepository;
import java.time.Instant;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class StripeWebhookEventRepositoryAdapter implements StripeWebhookEventRepository {

  private final JpaStripeWebhookEventRepository events;

  public StripeWebhookEventRepositoryAdapter(JpaStripeWebhookEventRepository events) {
    this.events = events;
  }

  /**
   * Insert-or-skip semantics, leaning on the PK uniqueness for race-safety. Runs in its own
   * transaction so a duplicate insert's rollback does not poison the outer handler transaction.
   */
  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public boolean recordReceived(String eventId, String eventType, Instant receivedAt) {
    if (events.existsById(eventId)) {
      return false;
    }
    try {
      events.save(new StripeWebhookEventJpaEntity(eventId, eventType, receivedAt));
      return true;
    } catch (DataIntegrityViolationException duplicate) {
      // Concurrent delivery slipped in between the existsById check and the save — treat as
      // duplicate.
      return false;
    }
  }

  @Override
  @Transactional
  public void markProcessed(String eventId, Instant processedAt) {
    events
        .findById(eventId)
        .ifPresent(
            row -> {
              row.setProcessedAt(processedAt);
              events.save(row);
            });
  }
}
