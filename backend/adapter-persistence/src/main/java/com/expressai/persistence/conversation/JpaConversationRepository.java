package com.expressai.persistence.conversation;

import com.expressai.domain.valuetype.CustomerMemory;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owner-admin threads are excluded from every collection read here by design (spec 2026-08-29);
 * single-row lookups keep returning them. The one exception is {@link #VISIBLE_TO_OWNER}: the
 * dashboard-facing reads (list, paused list, paused count) include an OWNER_ADMIN thread whose
 * number is no longer the bot's live admin phone (spec 2026-09-05 v2).
 */
interface JpaConversationRepository extends JpaRepository<ConversationJpaEntity, String> {

  /** The ONE "visible to the owner" predicate (spec 2026-09-05 v2): not hidden, and either a
   *  customer thread or an OWNER_ADMIN thread that is not the bot's LIVE admin line. "Live"
   *  means {@code admin_phone} AND {@code admin_phone_verified_at} both set — the same two
   *  checks as {@code Bot.hasVerifiedAdminPhone} — and the number is compared as the jid's
   *  digits before {@code @}. Every dashboard-facing read here builds on it, so the list, the
   *  {@code /bot} resume-all and the bot card's paused badge can never disagree. */
  String VISIBLE_TO_OWNER = " c.hiddenAt IS NULL AND c.channel NOT IN ('DASHBOARD', 'MANAGER')"
      + " AND (c.kind <> 'OWNER_ADMIN' OR NOT EXISTS ("
      + "SELECT 1 FROM BotJpaEntity b WHERE b.id = c.botId"
      + " AND b.adminPhone IS NOT NULL AND b.adminPhoneVerifiedAt IS NOT NULL"
      + " AND b.adminPhone = SUBSTRING(c.whatsappJid, 1, LOCATE('@', c.whatsappJid) - 1)))";

  Optional<ConversationJpaEntity> findByBotIdAndWhatsappJid(String botId, String whatsappJid);

  Optional<ConversationJpaEntity> findByBotIdAndReferralCode(String botId, String referralCode);

  /** Single-row lookup — unlike the collection queries below, this deliberately CAN return an
   *  OWNER_ADMIN row (it's the only way to find one). Ordered newest-updated-first so a bot with
   *  more than one row of the same kind (e.g. a re-linked OWNER_ADMIN admin phone — see
   *  {@code Conversation.markOwnerAdmin}'s sticky kind) resolves deterministically instead of
   *  throwing {@code IncorrectResultSizeDataAccessException}.
   *
   *  <p>The DASHBOARD owner thread is deliberately left out: every caller of this (WhatsApp
   *  alerts, web chat relay, unlink teardown) means the owner's PHONE thread. The dashboard
   *  thread is looked up by its jid instead. */
  @Query("SELECT c FROM ConversationJpaEntity c WHERE c.botId = :botId AND c.kind = :kind"
      + " AND c.channel NOT IN ('DASHBOARD', 'MANAGER') ORDER BY c.updatedAt DESC")
  List<ConversationJpaEntity> findPhoneThreadsByKind(
      @Param("botId") String botId, @Param("kind") String kind);

  @Query("SELECT c FROM ConversationJpaEntity c"
      + " WHERE c.botId = :botId AND c.kind <> 'OWNER_ADMIN'")
  List<ConversationJpaEntity> findByBotId(@Param("botId") String botId);

  @Query("SELECT c FROM ConversationJpaEntity c WHERE c.botId = :botId AND" + VISIBLE_TO_OWNER)
  List<ConversationJpaEntity> findByBotIdAndHiddenAtIsNull(@Param("botId") String botId);

  /** Paused threads a bare {@code /bot} resumes and the badge counts. A thread paused because
   *  its contact is MUTED (spec 2026-09-09) is excluded from both: it is not "waiting for the
   *  owner", and resume-all must not wipe the mute list. */
  @Query("SELECT c FROM ConversationJpaEntity c"
      + " WHERE c.botId = :botId AND c.botPausedAt IS NOT NULL AND c.pausedByContact = FALSE AND"
      + VISIBLE_TO_OWNER)
  List<ConversationJpaEntity> findByBotIdAndBotPausedAtIsNotNull(@Param("botId") String botId);

  /** The bot card's paused count: one grouped statement for every bot, on the same predicate.
   *  Rows are {@code [botId, count]}; bots with nothing paused are absent. */
  @Query("SELECT c.botId, COUNT(c) FROM ConversationJpaEntity c"
      + " WHERE c.botId IN :botIds AND c.botPausedAt IS NOT NULL AND c.pausedByContact = FALSE AND"
      + VISIBLE_TO_OWNER
      + " GROUP BY c.botId")
  List<Object[]> countPausedVisibleByBotIds(@Param("botIds") List<String> botIds);

  /** The unlink teardown clears private memory and checkpoints the transcript (see
   *  {@code ConversationRepository.checkpointAndMarkRead}). */
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Transactional
  @Query("UPDATE ConversationJpaEntity c SET c.contextCheckpointAt = :at, c.ownerLastReadAt = :at"
      + ", c.customerMemory = NULL"
      + " WHERE c.id = :id")
  int checkpointAndMarkRead(@Param("id") String id, @Param("at") Instant at);

  /** {@code ConversationRepository.eraseCounterpartData}'s column half: the counterpart's name,
   *  handle and memory go, and the thread is hidden. Never bumps {@code updatedAt}. */
  @Modifying(clearAutomatically = true)
  @Transactional
  @Query("UPDATE ConversationJpaEntity c SET c.contactName = NULL, c.externalUsername = NULL,"
      + " c.displayPhone = NULL, c.customerMemory = NULL, c.hiddenAt = :at,"
      + " c.supervisorNote = NULL, c.supervisorNoteAt = NULL, c.flagReason = NULL,"
      + " c.flaggedAt = NULL WHERE c.id = :id")
  int eraseCounterpartData(@Param("id") String id, @Param("at") Instant at);

  /** Compare-and-clear: only the note left at {@code at} goes, so a newer one survives. */
  @Modifying(clearAutomatically = true)
  @Transactional
  @Query("UPDATE ConversationJpaEntity c SET c.supervisorNote = NULL, c.supervisorNoteAt = NULL"
      + " WHERE c.id = :id AND c.supervisorNoteAt = :at")
  int clearSupervisorNote(@Param("id") String id, @Param("at") Instant at);

  @Modifying(clearAutomatically = true)
  @Transactional
  @Query("UPDATE ConversationJpaEntity c SET c.ownerReadAt = :at WHERE c.id = :id")
  int markDashboardRead(@Param("id") String id, @Param("at") Instant at);

  /** Compare-and-set: exactly one caller flips NULL to {@code at}; the count says who won. */
  @Modifying(clearAutomatically = true)
  @Transactional
  @Query("UPDATE ConversationJpaEntity c SET c.ownerGreetedAt = :at, c.ownerReadAt = :at"
      + " WHERE c.id = :id AND c.ownerGreetedAt IS NULL")
  int claimOwnerGreeting(@Param("id") String id, @Param("at") Instant at);

  /** The bots among {@code botIds} whose dashboard owner thread holds a message other than the
   *  greeting (a proactive post that carries a card). */
  @Query("SELECT DISTINCT c.botId FROM ConversationJpaEntity c, MessageJpaEntity m"
      + " WHERE m.conversationId = c.id AND c.channel = 'DASHBOARD' AND c.botId IN :botIds"
      + " AND NOT (m.origin = com.expressai.domain.enums.MessageOrigin.PROACTIVE"
      + " AND m.actionCard IS NOT NULL)")
  List<String> findBotsWithStartedOwnerThread(@Param("botIds") List<String> botIds);

  /** Rows are {@code [botId, count]}. */
  @Query("SELECT c.botId, COUNT(m) FROM ConversationJpaEntity c, MessageJpaEntity m"
      + " WHERE m.conversationId = c.id AND c.channel = 'DASHBOARD' AND c.botId IN :botIds"
      + " AND m.role = com.expressai.domain.enums.MessageRole.ASSISTANT"
      + " AND (c.ownerReadAt IS NULL OR m.createdAt > c.ownerReadAt)"
      + " GROUP BY c.botId")
  List<Object[]> countOwnerUnread(@Param("botIds") List<String> botIds);

  @Query("SELECT c FROM ConversationJpaEntity c"
      + " WHERE c.botId = :botId AND c.dailyReminderOptIn = TRUE AND c.kind <> 'OWNER_ADMIN'")
  List<ConversationJpaEntity> findByBotIdAndDailyReminderOptInTrue(@Param("botId") String botId);

  // Native: the subscription flag lives inside the meal_planner jsonb value.
  @Query(
      value = "SELECT * FROM conversations"
          + " WHERE bot_id = :botId AND meal_planner->>'enabled' = 'true' AND kind <> 'OWNER_ADMIN'",
      nativeQuery = true)
  List<ConversationJpaEntity> findWithMealPlannerEnabled(@Param("botId") String botId);

  @Transactional
  void deleteByBotId(String botId);

  @Query(value = """
      SELECT concat(length(id), ':', id, ':', cast(xmin as text))
      FROM conversations WHERE bot_id = :bot AND kind = 'CUSTOMER'
        AND channel IN ('WHATSAPP', 'INSTAGRAM', 'WEB')
        AND id = coalesce(:target, id)
      ORDER BY id FOR UPDATE
      """, nativeQuery = true)
  List<String> lockCustomerVersions(@Param("bot") String bot, @Param("target") String target);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(value = """
      DELETE FROM conversations WHERE bot_id = :bot AND kind = 'CUSTOMER'
        AND channel IN ('WHATSAPP', 'INSTAGRAM', 'WEB')
      """, nativeQuery = true)
  int deleteCustomers(@Param("bot") String bot);

  /** Lean listing for the owner agent's list_conversations tool. One statement, no message
   *  hydration. The correlated LATERAL is load-bearing: a plain grouped subquery has no
   *  {@code bot_id} predicate, so every call aggregated the WHOLE messages table before joining.
   *  A thread with no USER message has a NULL {@code last_inbound_at} and drops out on the
   *  {@code >=}. */
  @Query(
      value = """
          SELECT c.id, c.whatsapp_jid, c.display_phone, c.contact_name, c.created_at,
                 li.last_inbound_at, c.completed_order_count,
                 (c.bot_paused_at IS NOT NULL) AS bot_paused,
                 (c.owner_last_read_at IS NULL OR li.last_inbound_at > c.owner_last_read_at) AS unread
          FROM conversations c
          JOIN LATERAL (SELECT MAX(m.created_at) AS last_inbound_at
                        FROM messages m
                        WHERE m.conversation_id = c.id AND m.role = 'USER') li ON TRUE
          WHERE c.bot_id = :botId AND c.kind <> 'OWNER_ADMIN' AND li.last_inbound_at >= :since
          ORDER BY li.last_inbound_at DESC
          LIMIT :limit
          """,
      nativeQuery = true)
  List<Object[]> findRecentActivity(
      @Param("botId") String botId, @Param("since") Instant since, @Param("limit") int limit);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Transactional
  @Query("UPDATE ConversationJpaEntity c SET c.customerMemory = NULL"
      + " WHERE c.channel = 'MANAGER' AND c.id = :id")
  int clearManagerMemory(@Param("id") String id);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("UPDATE ConversationJpaEntity c SET c.updatedAt = "
      + "CASE WHEN c.updatedAt < :at THEN :at ELSE c.updatedAt END "
      + "WHERE c.id = :id AND c.kind = 'OWNER_ADMIN'")
  int touchOwner(@Param("id") String id, @Param("at") Instant at);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("UPDATE ConversationJpaEntity c SET c.customerMemory = :memory WHERE c.id = :id "
      + "AND c.contextCheckpointAt IS NOT DISTINCT FROM :checkpoint")
  int editOwnerMemory(@Param("id") String id, @Param("checkpoint") Instant checkpoint,
      @Param("memory") CustomerMemory memory);
}
