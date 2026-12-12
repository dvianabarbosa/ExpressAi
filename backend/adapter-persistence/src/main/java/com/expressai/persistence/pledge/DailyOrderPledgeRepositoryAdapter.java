package com.expressai.persistence.pledge;

import com.expressai.application.port.out.DailyOrderPledgeRepository;
import com.expressai.domain.entity.DailyOrderPledge;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderPledgeId;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class DailyOrderPledgeRepositoryAdapter implements DailyOrderPledgeRepository {

  private final JpaDailyOrderPledgeRepository jpa;

  public DailyOrderPledgeRepositoryAdapter(JpaDailyOrderPledgeRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public DailyOrderPledge save(DailyOrderPledge pledge) {
    DailyOrderPledgeJpaEntity row = jpa.findById(pledge.id().value())
        .orElseGet(() -> new DailyOrderPledgeJpaEntity(
            pledge.id().value(),
            pledge.botId().value(),
            pledge.conversationId().value(),
            pledge.serviceDate(),
            pledge.quantity(),
            pledge.createdAt(),
            pledge.updatedAt()));
    row.setQuantity(pledge.quantity());
    row.setPaidQuantity(pledge.paidQuantity());
    row.setPaidAt(pledge.paidAt().orElse(null));
    row.setUpdatedAt(pledge.updatedAt());
    jpa.save(row);
    return pledge;
  }

  @Override
  public Optional<DailyOrderPledge> findById(DailyOrderPledgeId id) {
    return jpa.findById(id.value()).map(DailyOrderPledgeRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<DailyOrderPledge> findByBotIdAndConversationIdAndServiceDate(
      BotId botId, ConversationId conversationId, LocalDate serviceDate) {
    return jpa
        .findByBotIdAndConversationIdAndServiceDate(
            botId.value(), conversationId.value(), serviceDate)
        .map(DailyOrderPledgeRepositoryAdapter::toDomain);
  }

  @Override
  public List<DailyOrderPledge> findByBotIdAndServiceDate(BotId botId, LocalDate serviceDate) {
    return jpa.findByBotIdAndServiceDate(botId.value(), serviceDate).stream()
        .map(DailyOrderPledgeRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public int sumRationsByBotIdAndServiceDate(BotId botId, LocalDate serviceDate) {
    return jpa.sumQuantityByBotIdAndServiceDate(botId.value(), serviceDate);
  }

  @Override
  public int sumPaidRationsByBotIdAndServiceDate(BotId botId, LocalDate serviceDate) {
    return jpa.sumPaidQuantityByBotIdAndServiceDate(botId.value(), serviceDate);
  }

  private static DailyOrderPledge toDomain(DailyOrderPledgeJpaEntity row) {
    return DailyOrderPledge.rehydrate(
        DailyOrderPledgeId.of(row.getId()),
        BotId.of(row.getBotId()),
        ConversationId.of(row.getConversationId()),
        row.getServiceDate(),
        row.getQuantity(),
        row.getPaidQuantity(),
        row.getPaidAt(),
        row.getCreatedAt(),
        row.getUpdatedAt());
  }
}
