package com.expressai.persistence.voicecall;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaVoiceCallRepository extends JpaRepository<VoiceCallJpaEntity, String> {

  Optional<VoiceCallJpaEntity> findByExternalCallId(String externalCallId);
}
