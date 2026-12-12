package com.expressai.persistence.templatebutton;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface JpaTemplateButtonActionRepository
    extends JpaRepository<TemplateButtonActionJpaEntity, String> {

  List<TemplateButtonActionJpaEntity> findByBotIdAndTemplateNameOrderByButtonIndexAsc(
      String botId, String templateName);

  /** Bulk DELETE issued immediately to the DB. A derived {@code deleteBy…} loads the rows and
   *  removes them in the persistence context, which Hibernate then flushes AFTER queued INSERTs —
   *  so re-saving the same (bot, template, button_index) on an edit collided with the not-yet-
   *  deleted old rows on {@code uq_template_button_actions} (a 500). {@code flushAutomatically}
   *  pushes any pending state first, then this runs as a real DB delete before the new inserts. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("DELETE FROM TemplateButtonActionJpaEntity t "
      + "WHERE t.botId = :botId AND t.templateName = :templateName")
  @Transactional
  void deleteByBotIdAndTemplateName(
      @Param("botId") String botId, @Param("templateName") String templateName);
}
