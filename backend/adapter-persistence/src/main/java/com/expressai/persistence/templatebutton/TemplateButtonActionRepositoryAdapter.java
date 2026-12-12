package com.expressai.persistence.templatebutton;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.TemplateButtonActionRepository;
import com.expressai.domain.entity.TemplateButtonAction;
import com.expressai.domain.id.BotId;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class TemplateButtonActionRepositoryAdapter implements TemplateButtonActionRepository {

  private final JpaTemplateButtonActionRepository jpa;
  private final IdGenerator ids;
  private final Clock clock;

  public TemplateButtonActionRepositoryAdapter(
      JpaTemplateButtonActionRepository jpa, IdGenerator ids, Clock clock) {
    this.jpa = jpa;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  public List<TemplateButtonAction> findByBotIdAndTemplateName(BotId botId, String templateName) {
    return jpa.findByBotIdAndTemplateNameOrderByButtonIndexAsc(botId.value(), templateName).stream()
        .map(TemplateButtonActionRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  @Transactional
  public void replaceForTemplate(
      BotId botId, String templateName, List<TemplateButtonAction> actions) {
    jpa.deleteByBotIdAndTemplateName(botId.value(), templateName);
    Instant now = clock.now();
    for (TemplateButtonAction a : actions) {
      jpa.save(new TemplateButtonActionJpaEntity(
          ids.newId(),
          botId.value(),
          templateName,
          a.buttonIndex(),
          a.type(),
          a.param(),
          now,
          now));
    }
  }

  private static TemplateButtonAction toDomain(TemplateButtonActionJpaEntity row) {
    return new TemplateButtonAction(
        BotId.of(row.getBotId()),
        row.getTemplateName(),
        row.getButtonIndex(),
        row.getActionType(),
        row.getActionParam());
  }
}
