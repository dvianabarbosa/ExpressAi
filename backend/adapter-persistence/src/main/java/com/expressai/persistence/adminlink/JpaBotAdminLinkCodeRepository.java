package com.expressai.persistence.adminlink;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaBotAdminLinkCodeRepository
    extends JpaRepository<BotAdminLinkCodeJpaEntity, String> {

  Optional<BotAdminLinkCodeJpaEntity> findByConfirmTokenHashAndConfirmExpiresAtAfter(
      String confirmTokenHash, Instant now);
}
