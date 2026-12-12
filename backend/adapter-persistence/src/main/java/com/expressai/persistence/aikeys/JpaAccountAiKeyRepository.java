package com.expressai.persistence.aikeys;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaAccountAiKeyRepository extends JpaRepository<AccountAiKeyJpaEntity, AccountAiKeyId> {

  @Query("select k from AccountAiKeyJpaEntity k where k.id.userId = :userId "
      + "order by k.id.provider")
  List<AccountAiKeyJpaEntity> findByUser(@Param("userId") String userId);

  @Query("select k from AccountAiKeyJpaEntity k where k.status = 'FAILING' "
      + "and k.failingNotifiedAt is null order by k.failingSince")
  List<AccountAiKeyJpaEntity> findFailingUnnotified();

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update AccountAiKeyJpaEntity k set k.failingNotifiedAt = :at "
      + "where k.id.userId = :userId and k.id.provider = :provider and k.status = 'FAILING' "
      + "and k.failingNotifiedAt is null")
  int claimFailingNotice(@Param("userId") String userId, @Param("provider") String provider,
      @Param("at") Instant at);

  @Query("select b.userId from BotJpaEntity b where b.id = :botId")
  Optional<String> findOwnerOfBot(@Param("botId") String botId);
}
