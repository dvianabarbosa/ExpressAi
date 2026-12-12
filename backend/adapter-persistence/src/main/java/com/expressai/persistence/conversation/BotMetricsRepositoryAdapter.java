package com.expressai.persistence.conversation;

import com.expressai.application.port.out.BotMetricsRepository;
import com.expressai.domain.id.BotId;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aggregates per-bot activity counts in SQL — two grouped queries per window, plus one for the
 * paused count, regardless of how many bots or conversations the owner has.
 */
@Repository
@Transactional(readOnly = true)
public class BotMetricsRepositoryAdapter implements BotMetricsRepository {

  private static final String NEW_CONVERSATIONS_SQL = """
      SELECT c.bot_id, COUNT(*)
      FROM conversations c
      WHERE c.bot_id IN (:botIds) AND c.created_at >= :from AND c.created_at < :to AND c.kind <> 'OWNER_ADMIN'
      GROUP BY c.bot_id
      """;

  // FILTER keeps it one pass over the window's messages. "Human-touched" = an owner echo from
  // the WhatsApp Business app (role OWNER) or a manual panel reply (ASSISTANT + manual_reply).
  private static final String ACTIVITY_SQL = """
      SELECT c.bot_id,
             COUNT(DISTINCT m.conversation_id) FILTER (WHERE m.role = 'USER'),
             COUNT(DISTINCT m.conversation_id) FILTER (WHERE m.role = 'OWNER' OR m.manual_reply)
      FROM messages m
      JOIN conversations c ON c.id = m.conversation_id
      WHERE c.bot_id IN (:botIds) AND m.created_at >= :from AND m.created_at < :to AND c.kind <> 'OWNER_ADMIN'
      GROUP BY c.bot_id
      """;

  @PersistenceContext
  private EntityManager em;

  // The paused count lives on the conversation repository so it shares its VISIBLE_TO_OWNER
  // predicate with the dashboard list and the /bot resume-all (spec 2026-09-05 v2).
  private final JpaConversationRepository conversationsJpa;

  public BotMetricsRepositoryAdapter(JpaConversationRepository conversationsJpa) {
    this.conversationsJpa = conversationsJpa;
  }

  @Override
  public List<WindowStats> windowStats(List<BotId> botIds, Instant from, Instant to) {
    if (botIds.isEmpty()) {
      return List.of();
    }
    List<String> ids = botIds.stream().map(BotId::value).toList();

    Map<String, long[]> byBot = new HashMap<>();
    for (Object[] row : rows(NEW_CONVERSATIONS_SQL, ids, from, to)) {
      byBot.computeIfAbsent((String) row[0], k -> new long[3])[0] = asLong(row[1]);
    }
    for (Object[] row : rows(ACTIVITY_SQL, ids, from, to)) {
      long[] counts = byBot.computeIfAbsent((String) row[0], k -> new long[3]);
      counts[1] = asLong(row[1]);
      counts[2] = asLong(row[2]);
    }

    return byBot.entrySet().stream()
        .map(e -> new WindowStats(
            BotId.of(e.getKey()), e.getValue()[0], e.getValue()[1], e.getValue()[2]))
        .toList();
  }

  @Override
  public Map<BotId, Long> pausedConversations(List<BotId> botIds) {
    if (botIds.isEmpty()) {
      return Map.of();
    }
    Map<BotId, Long> out = new HashMap<>();
    for (Object[] row : conversationsJpa.countPausedVisibleByBotIds(
        botIds.stream().map(BotId::value).toList())) {
      out.put(BotId.of((String) row[0]), asLong(row[1]));
    }
    return out;
  }

  @SuppressWarnings("unchecked")
  private List<Object[]> rows(String sql, List<String> botIds, Instant from, Instant to) {
    return em.createNativeQuery(sql)
        .setParameter("botIds", botIds)
        .setParameter("from", from)
        .setParameter("to", to)
        .getResultList();
  }

  private static long asLong(Object value) {
    return value == null ? 0 : ((Number) value).longValue();
  }
}
