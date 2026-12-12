package com.expressai.persistence.user;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaUserRepository extends JpaRepository<UserJpaEntity, String> {

  Optional<UserJpaEntity> findByEmail(String email);
}
