package com.expressai.persistence.automationrequest;

import com.expressai.application.port.out.AutomationRequestRepository;
import com.expressai.domain.entity.AutomationRequest;
import com.expressai.domain.enums.AutomationRequestStatus;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class AutomationRequestRepositoryAdapter implements AutomationRequestRepository {

  private final JpaAutomationRequestRepository jpa;

  public AutomationRequestRepositoryAdapter(JpaAutomationRequestRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public AutomationRequest save(AutomationRequest request) {
    jpa.save(new AutomationRequestJpaEntity(
        request.id(),
        request.botId().value(),
        request.requesterId().value(),
        request.botCategory().name(),
        request.description(),
        request.status().name(),
        request.createdAt()));
    return request;
  }

  @Override
  public List<AutomationRequest> findByBot(BotId botId) {
    return jpa.findByBotIdOrderByCreatedAtDesc(botId.value()).stream()
        .map(AutomationRequestRepositoryAdapter::toDomain)
        .toList();
  }

  private static AutomationRequest toDomain(AutomationRequestJpaEntity row) {
    return AutomationRequest.rehydrate(
        row.getId(),
        BotId.of(row.getBotId()),
        UserId.of(row.getRequesterId()),
        BotCategory.fromString(row.getBotCategory()),
        row.getDescription(),
        AutomationRequestStatus.valueOf(row.getStatus()),
        row.getCreatedAt());
  }
}
