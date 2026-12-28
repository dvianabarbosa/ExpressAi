package com.expressai.persistence.contact;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaBotContactRepository extends JpaRepository<BotContactJpaEntity, BotContactId> {

  /** Muted first, then by name with nameless rows last, then phone — the order the Settings
   *  card shows. */
  @Query("SELECT c FROM BotContactJpaEntity c WHERE c.id.botId = :botId"
      + " ORDER BY c.muted DESC, CASE WHEN c.name IS NULL THEN 1 ELSE 0 END, c.name, c.id.phone")
  List<BotContactJpaEntity> findByBotIdOrdered(@Param("botId") String botId);

  @Query("SELECT COUNT(c) > 0 FROM BotContactJpaEntity c"
      + " WHERE c.id.botId = :botId AND c.id.phone = :phone AND c.muted = TRUE")
  boolean existsMuted(@Param("botId") String botId, @Param("phone") String phone);

  @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT c FROM BotContactJpaEntity c WHERE c.id = :id")
  java.util.Optional<BotContactJpaEntity> findForUpdate(@Param("id") BotContactId id);

  long countByIdBotId(String botId);
}
