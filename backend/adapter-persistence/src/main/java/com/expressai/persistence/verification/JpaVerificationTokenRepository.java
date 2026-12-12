package com.expressai.persistence.verification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

interface JpaVerificationTokenRepository
    extends JpaRepository<VerificationTokenJpaEntity, VerificationTokenJpaEntity.Pk> {

  @Transactional
  void deleteByPkIdentifier(String identifier);
}
