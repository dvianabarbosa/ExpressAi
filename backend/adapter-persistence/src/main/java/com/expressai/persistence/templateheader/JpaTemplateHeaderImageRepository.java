package com.expressai.persistence.templateheader;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface JpaTemplateHeaderImageRepository
    extends JpaRepository<TemplateHeaderImageJpaEntity, String> {

  Optional<TemplateHeaderImageJpaEntity> findByBotIdAndTemplateName(
      String botId, String templateName);

  /** Bulk DELETE issued immediately, mirroring {@code JpaTemplateButtonActionRepository}: the
   *  put() path deletes-then-inserts the same (bot_id, template_name), and a deferred delete
   *  would flush after the insert and trip {@code uq_template_header_images}. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("DELETE FROM TemplateHeaderImageJpaEntity t "
      + "WHERE t.botId = :botId AND t.templateName = :templateName")
  @Transactional
  void deleteByBotIdAndTemplateName(
      @Param("botId") String botId, @Param("templateName") String templateName);
}
