package com.expressai.application.port.out;

import com.expressai.domain.entity.Integration;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import java.util.List;
import java.util.Optional;

public interface IntegrationRepository {

  Optional<Integration> findById(IntegrationId id);

  Optional<Integration> findByBotIdAndType(BotId botId, IntegrationType type);

  List<Integration> findByBotId(BotId botId);

  Integration save(Integration integration);
}
