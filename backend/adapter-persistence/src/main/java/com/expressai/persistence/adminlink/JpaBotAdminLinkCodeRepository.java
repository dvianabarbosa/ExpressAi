package com.expressai.persistence.adminlink;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaBotAdminLinkCodeRepository
    extends JpaRepository<BotAdminLinkCodeJpaEntity, String> {

  Optional<BotAdminLinkCodeJpaEntity> findByConfirmTokenHashAndConfirmExpiresAtAfter(
      String confirmTokenHash, Instant now);

  @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
  @org.springframework.data.jpa.repository.Query("""
      DELETE FROM BotAdminLinkCodeJpaEntity c WHERE c.botId = ?1 AND c.pendingPhone = ?2
        AND c.confirmTokenHash = ?3 AND c.confirmExpiresAt > ?4
      """)
  int consumePending(String bot, String phone, String hash, Instant now);
}
