package com.expressai.persistence.templateheader;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.TemplateHeaderImageRepository;
import com.expressai.domain.entity.TemplateHeaderImage;
import com.expressai.domain.id.BotId;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class TemplateHeaderImageRepositoryAdapter implements TemplateHeaderImageRepository {

  private final JpaTemplateHeaderImageRepository jpa;
  private final IdGenerator ids;
  private final Clock clock;

  public TemplateHeaderImageRepositoryAdapter(
      JpaTemplateHeaderImageRepository jpa, IdGenerator ids, Clock clock) {
    this.jpa = jpa;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  public Optional<TemplateHeaderImage> findByBotIdAndTemplateName(
      BotId botId, String templateName) {
    return jpa.findByBotIdAndTemplateName(botId.value(), templateName)
        .map(TemplateHeaderImageRepositoryAdapter::toDomain);
  }

  @Override
  @Transactional
  public void put(TemplateHeaderImage image) {
    jpa.deleteByBotIdAndTemplateName(image.botId().value(), image.templateName());
    Instant now = clock.now();
    jpa.save(new TemplateHeaderImageJpaEntity(
        ids.newId(),
        image.botId().value(),
        image.templateName(),
        image.storageKey(),
        image.mimeType(),
        now,
        now));
  }

  @Override
  @Transactional
  public void deleteByBotIdAndTemplateName(BotId botId, String templateName) {
    jpa.deleteByBotIdAndTemplateName(botId.value(), templateName);
  }

  private static TemplateHeaderImage toDomain(TemplateHeaderImageJpaEntity row) {
    return new TemplateHeaderImage(
        BotId.of(row.getBotId()),
        row.getTemplateName(),
        row.getStorageKey(),
        row.getMimeType());
  }
}
