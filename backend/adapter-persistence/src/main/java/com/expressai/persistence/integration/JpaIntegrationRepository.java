package com.expressai.persistence.integration;

import com.expressai.domain.enums.IntegrationType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaIntegrationRepository extends JpaRepository<IntegrationJpaEntity, String> {

  Optional<IntegrationJpaEntity> findByBotIdAndType(String botId, IntegrationType type);

  List<IntegrationJpaEntity> findByBotId(String botId);
}
