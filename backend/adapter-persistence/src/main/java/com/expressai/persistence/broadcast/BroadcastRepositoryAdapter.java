package com.expressai.persistence.broadcast;

import com.expressai.application.port.out.BroadcastRepository;
import com.expressai.domain.entity.Broadcast;
import com.expressai.domain.entity.BroadcastRecipient;
import com.expressai.domain.enums.MessageDeliveryStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.BroadcastRecipientId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class BroadcastRepositoryAdapter implements BroadcastRepository {

  private final JpaBroadcastRepository broadcastsJpa;
  private final JpaBroadcastRecipientRepository recipientsJpa;

  public BroadcastRepositoryAdapter(
      JpaBroadcastRepository broadcastsJpa, JpaBroadcastRecipientRepository recipientsJpa) {
    this.broadcastsJpa = broadcastsJpa;
    this.recipientsJpa = recipientsJpa;
  }

  @Override
  @Transactional
  public Broadcast save(Broadcast broadcast) {
    if (!broadcastsJpa.existsById(broadcast.id().value())) {
      broadcastsJpa.save(new BroadcastJpaEntity(
          broadcast.id().value(),
          broadcast.botId().value(),
          broadcast.templateName(),
          broadcast.language(),
          broadcast.headerParams(),
          broadcast.bodyParams(),
          broadcast.createdAt()));
    }

    Set<String> existing = recipientsJpa
        .findByBroadcastIdOrderByCreatedAtAsc(broadcast.id().value())
        .stream()
        .map(BroadcastRecipientJpaEntity::getId)
        .collect(Collectors.toCollection(HashSet::new));

    for (BroadcastRecipient r : broadcast.recipients()) {
      if (existing.contains(r.id().value())) continue;
      recipientsJpa.save(new BroadcastRecipientJpaEntity(
          r.id().value(),
          r.broadcastId().value(),
          r.conversationId().value(),
          r.jid().value(),
          r.messageId().value(),
          r.wabaMessageId().orElse(null),
          r.status(),
          r.failureReason().orElse(null),
          r.createdAt()));
    }
    return broadcast;
  }

  @Override
  public Optional<Broadcast> findById(BroadcastId id) {
    return broadcastsJpa.findById(id.value()).map(this::toDomain);
  }

  @Override
  public List<Broadcast> findByBotId(BotId botId) {
    return broadcastsJpa.findByBotIdOrderByCreatedAtDesc(botId.value()).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  @Transactional
  public void delete(BroadcastId id) {
    if (id == null) {
      return;
    }
    // Remove the child recipient rows first; the broadcasts row has no DB-level cascade.
    recipientsJpa.deleteByBroadcastId(id.value());
    broadcastsJpa.deleteById(id.value());
  }

  @Override
  @Transactional
  public void attachRecipientWabaMessageId(BroadcastRecipientId id, String wabaMessageId) {
    if (id == null || wabaMessageId == null || wabaMessageId.isBlank()) {
      return;
    }
    recipientsJpa.findById(id.value()).ifPresent(row -> {
      row.setWabaMessageId(wabaMessageId);
      recipientsJpa.save(row);
    });
  }

  @Override
  @Transactional
  public void markRecipientFailed(BroadcastRecipientId id, String failureReason) {
    if (id == null) {
      return;
    }
    recipientsJpa.findById(id.value()).ifPresent(row -> {
      row.setDeliveryStatus(MessageDeliveryStatus.FAILED);
      if (failureReason != null && !failureReason.isBlank()) {
        row.setFailureReason(failureReason);
      }
      recipientsJpa.save(row);
    });
  }

  @Override
  @Transactional
  public void updateRecipientStatusByWabaMessageId(
      String wabaMessageId, MessageDeliveryStatus status, String failureReason) {
    if (wabaMessageId == null || wabaMessageId.isBlank() || status == null) {
      return;
    }
    recipientsJpa.findByWabaMessageId(wabaMessageId).ifPresent(row -> {
      if (!shouldUpgrade(row.getDeliveryStatus(), status)) {
        return;
      }
      row.setDeliveryStatus(status);
      if (status == MessageDeliveryStatus.FAILED && failureReason != null && !failureReason.isBlank()) {
        row.setFailureReason(failureReason);
      }
      recipientsJpa.save(row);
    });
  }

  /** Same out-of-order guard as the conversation message status: never regress a higher-progress
   *  state. FAILED is terminal and recorded whenever it arrives. */
  private static boolean shouldUpgrade(MessageDeliveryStatus current, MessageDeliveryStatus next) {
    if (current == next) return false;
    if (next == MessageDeliveryStatus.FAILED || current == MessageDeliveryStatus.FAILED) {
      return next == MessageDeliveryStatus.FAILED;
    }
    return rank(next) > rank(current);
  }

  private static int rank(MessageDeliveryStatus status) {
    return switch (status) {
      case SENT -> 0;
      case DELIVERED -> 1;
      case READ -> 2;
      case FAILED -> -1;
    };
  }

  private Broadcast toDomain(BroadcastJpaEntity row) {
    List<BroadcastRecipient> recipients = recipientsJpa
        .findByBroadcastIdOrderByCreatedAtAsc(row.getId())
        .stream()
        .map(r -> BroadcastRecipient.rehydrate(
            BroadcastRecipientId.of(r.getId()),
            BroadcastId.of(r.getBroadcastId()),
            ConversationId.of(r.getConversationId()),
            WhatsappJid.of(r.getWhatsappJid()),
            MessageId.of(r.getMessageId()),
            r.getCreatedAt(),
            r.getWabaMessageId(),
            r.getDeliveryStatus() == null ? MessageDeliveryStatus.SENT : r.getDeliveryStatus(),
            r.getFailureReason()))
        .toList();
    return Broadcast.rehydrate(
        BroadcastId.of(row.getId()),
        BotId.of(row.getBotId()),
        row.getTemplateName(),
        row.getLanguage(),
        row.getHeaderParams(),
        row.getBodyParams(),
        row.getCreatedAt(),
        recipients);
  }
}
