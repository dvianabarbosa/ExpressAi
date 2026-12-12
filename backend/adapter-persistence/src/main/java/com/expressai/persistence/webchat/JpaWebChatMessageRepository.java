package com.expressai.persistence.webchat;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaWebChatMessageRepository extends JpaRepository<WebChatMessageJpaEntity, Long> {

  List<WebChatMessageJpaEntity> findBySessionIdAndSeqGreaterThanOrderBySeqAsc(
      String sessionId, long afterSeq);

  int countBySessionIdAndDirection(String sessionId, String direction);

  int countByBotIdAndDirectionAndCreatedAtGreaterThanEqual(
      String botId, String direction, Instant since);

  @Query("select min(m.seq) from WebChatMessageJpaEntity m "
      + "where m.sessionId = :sessionId and m.direction = 'VISITOR'")
  Long firstVisitorSeq(@Param("sessionId") String sessionId);

  Optional<WebChatMessageJpaEntity> findFirstByBotIdAndForwardWamid(String botId, String wamid);

  List<WebChatMessageJpaEntity> findByBotIdAndForwardStateOrderBySeqAsc(
      String botId, String forwardState);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("update WebChatMessageJpaEntity m set m.forwardState = 'SENDING' "
      + "where m.seq = :seq and m.forwardState = 'HELD'")
  int claim(@Param("seq") long seq);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("update WebChatMessageJpaEntity m set m.forwardState = :state, "
      + "m.forwardWamid = :wamid where m.seq = :seq")
  int settle(@Param("seq") long seq, @Param("state") String state, @Param("wamid") String wamid);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("update WebChatMessageJpaEntity m set m.forwardState = :state where m.seq = :seq")
  int setState(@Param("seq") long seq, @Param("state") String state);
}
