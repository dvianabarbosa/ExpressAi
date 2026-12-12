package com.expressai.persistence.instagrampost;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaInstagramPostRepository
    extends JpaRepository<InstagramPostJpaEntity, String> {

  List<InstagramPostJpaEntity> findByBotIdOrderByCreatedAtDesc(String botId, Limit limit);

  List<InstagramPostJpaEntity> findByBotIdAndStatusOrderByPublishedAtDesc(
      String botId, String status, Limit limit);

  List<InstagramPostJpaEntity> findByStatusAndScheduledAtLessThanEqualOrderByScheduledAtAsc(
      String status, Instant now, Limit limit);

  int countByBotIdAndCreatedAtGreaterThanEqual(String botId, Instant since);

  /** Keys off {@code generation_started_at}, not {@code created_at}: a retry restarts this
   *  timeout clock without touching created_at (see {@code InstagramPost.markRetrying}), so a
   *  row retried after sitting FAILED past the timeout does not immediately look stuck again. */
  List<InstagramPostJpaEntity> findByStatusAndGenerationStartedAtLessThanOrderByGenerationStartedAtAsc(
      String status, Instant before, Limit limit);

  /** Owner-scoped so a multi-bot account shares one monthly quota. Native because the bot
   *  entity's owner column (bots.user_id) is not part of this aggregate's JPQL model. */
  @Query(value = "SELECT count(*) FROM instagram_posts p JOIN bots b ON p.bot_id = b.id "
      + "WHERE b.user_id = :ownerId AND p.created_at >= :since", nativeQuery = true)
  int countCreatedByOwnerSince(@Param("ownerId") String ownerId, @Param("since") Instant since);

  /** The claim. One conditional UPDATE covering every state a post can legally be published
   *  from, so exactly one caller can ever get a 1 back.
   *
   *  <p>DRAFT and FAILED are in the set, not just SCHEDULED: the publish leg against Meta takes
   *  tens of seconds (the container poll), and until it returns the row still reads DRAFT. A
   *  reload, a second tab or a proxy retry in that window would otherwise put a second real post
   *  on the owner's public feed. */
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("update InstagramPostJpaEntity p set p.status = 'PUBLISHING' "
      + "where p.id = :id and p.status in ('SCHEDULED','DRAFT','FAILED')")
  int claim(@Param("id") String id);
}
