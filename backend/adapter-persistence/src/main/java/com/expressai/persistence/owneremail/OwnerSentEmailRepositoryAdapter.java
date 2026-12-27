package com.expressai.persistence.owneremail;

import com.expressai.application.port.out.OwnerSentEmailRepository;
import com.expressai.domain.entity.OwnerSentEmail;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class OwnerSentEmailRepositoryAdapter implements OwnerSentEmailRepository {

  private final JpaOwnerSentEmailRepository jpa;

  public OwnerSentEmailRepositoryAdapter(JpaOwnerSentEmailRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public void save(OwnerSentEmail email) {
    jpa.save(toRow(email));
  }

  @Override
  public Optional<OwnerSentEmail> findByMessageId(String messageId) {
    return jpa.findById(messageId).map(OwnerSentEmailRepositoryAdapter::toDomain);
  }

  @Override
  public List<BotId> botIdsWithUnrepliedSince(Instant since) {
    return jpa.distinctBotIdsWithUnrepliedSince(since).stream().map(BotId::of).toList();
  }

  @Override
  public List<OwnerSentEmail> findUnrepliedByBotSince(BotId botId, Instant since) {
    return jpa
        .findByBotIdAndRepliedAtIsNullAndSentAtGreaterThanEqualOrderBySentAtAsc(
            botId.value(), since)
        .stream()
        .map(OwnerSentEmailRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<OwnerSentEmail> findRepliedUnnotifiedByConversation(ConversationId conversationId) {
    return jpa
        .findByConversationIdAndRepliedAtIsNotNullAndNotifiedAtIsNullOrderByRepliedAtAsc(
            conversationId.value())
        .stream()
        .map(OwnerSentEmailRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public boolean tryMarkNotified(String messageId, Instant at) {
    return jpa.tryMarkNotified(messageId, at) == 1;
  }

  static OwnerSentEmailJpaEntity toRow(OwnerSentEmail email) {
    return new OwnerSentEmailJpaEntity(
        email.messageId(),
        email.botId().value(),
        email.conversationId().value(),
        email.toAddress(),
        email.subject(),
        email.sentAt(),
        email.repliedAt().orElse(null),
        email.replyFrom().orElse(null),
        email.replySubject().orElse(null),
        email.notifiedAt().orElse(null));
  }

  static OwnerSentEmail toDomain(OwnerSentEmailJpaEntity row) {
    return OwnerSentEmail.rehydrate(
        row.getMessageId(),
        BotId.of(row.getBotId()),
        ConversationId.of(row.getConversationId()),
        row.getToAddress(),
        row.getSubject(),
        row.getSentAt(),
        row.getRepliedAt(),
        row.getReplyFrom(),
        row.getReplySubject(),
        row.getNotifiedAt());
  }

  @Override
  public List<BotId> botIdsWithHeldReplies() {
    return jpa.distinctBotIdsWithHeldReplies().stream().map(BotId::of).toList();
  }
}
