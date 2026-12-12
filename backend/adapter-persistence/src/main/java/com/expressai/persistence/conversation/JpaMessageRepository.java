package com.expressai.persistence.conversation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface JpaMessageRepository extends JpaRepository<MessageJpaEntity, String> {

  List<MessageJpaEntity> findByConversationIdOrderByCreatedAtAsc(String conversationId);

  /** Most-recent page of a conversation (newest first). Use with {@code PageRequest.of(0, limit)}
   *  to read the latest window without loading the whole history. */
  List<MessageJpaEntity> findByConversationIdOrderByCreatedAtDesc(
      String conversationId, Pageable pageable);

  /** A page of older messages for paging upward — those strictly before {@code before}, newest
   *  first. */
  List<MessageJpaEntity> findByConversationIdAndCreatedAtLessThanOrderByCreatedAtDesc(
      String conversationId, Instant before, Pageable pageable);

  List<MessageJpaEntity> findByConversationIdAndIdIn(String conversationId, Set<String> ids);

  Optional<MessageJpaEntity> findByWabaMessageId(String wabaMessageId);

  /** One bulk statement (a derived delete would load every row first). */
  @Modifying(clearAutomatically = true)
  @Transactional
  @Query("DELETE FROM MessageJpaEntity m WHERE m.conversationId = :conversationId")
  int deleteAllOfConversation(@Param("conversationId") String conversationId);
}
