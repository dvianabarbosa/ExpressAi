package com.expressai.persistence.automationrequest;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaAutomationRequestRepository extends JpaRepository<AutomationRequestJpaEntity, String> {

  List<AutomationRequestJpaEntity> findByBotIdOrderByCreatedAtDesc(String botId);
}
