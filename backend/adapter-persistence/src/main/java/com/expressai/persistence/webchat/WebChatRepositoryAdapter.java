package com.expressai.persistence.webchat;

import com.expressai.application.port.out.WebChatRepository;
import com.expressai.domain.entity.WebChatMessage;
import com.expressai.domain.entity.WebChatMessage.Direction;
import com.expressai.domain.entity.WebChatMessage.ForwardState;
import com.expressai.domain.entity.WebChatSession;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.WebChatSessionId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class WebChatRepositoryAdapter implements WebChatRepository {

  private final JpaWebChatSessionRepository sessions;
  private final JpaWebChatMessageRepository messages;

  public WebChatRepositoryAdapter(
      JpaWebChatSessionRepository sessions, JpaWebChatMessageRepository messages) {
    this.sessions = sessions;
    this.messages = messages;
  }

  @Override
  @Transactional
  public void saveSession(WebChatSession s) {
    sessions.save(new WebChatSessionJpaEntity(
        s.id().value(), s.botId().value(), s.code(), s.visitorName(), s.context(),
        s.createdAt(), s.lastVisitorAt(), s.alertedAt(),
        s.conversationId() == null ? null : s.conversationId().value()));
  }

  @Override
  public Optional<WebChatSession> findSession(BotId botId, WebChatSessionId id) {
    return sessions.findByIdAndBotId(id.value(), botId.value())
        .map(WebChatRepositoryAdapter::toDomain);
  }

  @Override
  public boolean codeInUseSince(BotId botId, String code, Instant since) {
    return sessions.existsByBotIdAndCodeAndCreatedAtGreaterThanEqual(botId.value(), code, since);
  }

  @Override
  @Transactional
  public WebChatMessage append(WebChatMessage m) {
    WebChatMessageJpaEntity row = messages.saveAndFlush(new WebChatMessageJpaEntity(
        m.sessionId().value(), m.botId().value(), m.direction().name(), m.text(),
        m.forwardState() == null ? null : m.forwardState().name(), m.forwardWamid(),
        m.createdAt()));
    return toDomain(row);
  }

  @Override
  public List<WebChatMessage> findAfter(WebChatSessionId sessionId, long afterSeq) {
    return messages.findBySessionIdAndSeqGreaterThanOrderBySeqAsc(sessionId.value(), afterSeq)
        .stream().map(WebChatRepositoryAdapter::toDomain).toList();
  }

  @Override
  public int countVisitorMessages(WebChatSessionId sessionId) {
    return messages.countBySessionIdAndDirection(sessionId.value(), Direction.VISITOR.name());
  }

  @Override
  public int countVisitorMessagesSince(BotId botId, Instant since) {
    return messages.countByBotIdAndDirectionAndCreatedAtGreaterThanEqual(
        botId.value(), Direction.VISITOR.name(), since);
  }

  @Override
  public Optional<Long> firstVisitorSeq(WebChatSessionId sessionId) {
    return Optional.ofNullable(messages.firstVisitorSeq(sessionId.value()));
  }

  @Override
  public Optional<WebChatMessage> findByForwardWamid(BotId botId, String wamid) {
    return messages.findFirstByBotIdAndForwardWamid(botId.value(), wamid)
        .map(WebChatRepositoryAdapter::toDomain);
  }

  @Override
  public List<WebChatMessage> findHeld(BotId botId) {
    return messages.findByBotIdAndForwardStateOrderBySeqAsc(
            botId.value(), ForwardState.HELD.name())
        .stream().map(WebChatRepositoryAdapter::toDomain).toList();
  }

  @Override
  @Transactional
  public boolean claimForSend(long seq) {
    return messages.claim(seq) == 1;
  }

  @Override
  @Transactional
  public void markSent(long seq, String wamid) {
    messages.settle(seq, ForwardState.SENT.name(), wamid);
  }

  @Override
  @Transactional
  public void markFailed(long seq) {
    messages.setState(seq, ForwardState.FAILED.name());
  }

  @Override
  @Transactional
  public void markExpired(long seq) {
    messages.setState(seq, ForwardState.EXPIRED.name());
  }

  private static WebChatSession toDomain(WebChatSessionJpaEntity e) {
    return new WebChatSession(
        WebChatSessionId.of(e.getId()), BotId.of(e.getBotId()), e.getCode(),
        e.getVisitorName(), e.getContext(), e.getCreatedAt(), e.getLastVisitorAt(),
        e.getAlertedAt(),
        e.getConversationId() == null ? null : ConversationId.of(e.getConversationId()));
  }

  private static WebChatMessage toDomain(WebChatMessageJpaEntity e) {
    return new WebChatMessage(
        e.getSeq(), WebChatSessionId.of(e.getSessionId()), BotId.of(e.getBotId()),
        Direction.valueOf(e.getDirection()), e.getText(),
        e.getForwardState() == null ? null : ForwardState.valueOf(e.getForwardState()),
        e.getForwardWamid(), e.getCreatedAt());
  }
}
