package com.expressai.persistence.conversation;

import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.enums.MessageDeliveryStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ConversationRepositoryAdapter implements ConversationRepository {

  private final JpaConversationRepository conversationsJpa;
  private final JpaMessageRepository messagesJpa;

  public ConversationRepositoryAdapter(
      JpaConversationRepository conversationsJpa, JpaMessageRepository messagesJpa) {
    this.conversationsJpa = conversationsJpa;
    this.messagesJpa = messagesJpa;
  }

  @Override
  public Optional<Conversation> findById(ConversationId id) {
    return conversationsJpa.findById(id.value()).map(this::toDomain);
  }

  @Override
  public Optional<BotId> findBotId(ConversationId id) {
    return conversationsJpa.findById(id.value()).map(row -> BotId.of(row.getBotId()));
  }

  @Override
  public List<Message> findMessages(ConversationId id, int limit, Instant before) {
    PageRequest page = PageRequest.of(0, Math.max(1, limit));
    List<MessageJpaEntity> rows = (before == null)
        ? messagesJpa.findByConversationIdOrderByCreatedAtDesc(id.value(), page)
        : messagesJpa.findByConversationIdAndCreatedAtLessThanOrderByCreatedAtDesc(
            id.value(), before, page);
    // Rows come back newest-first; flip to chronological order for the thread view.
    List<Message> messages = new ArrayList<>(rows.size());
    for (int i = rows.size() - 1; i >= 0; i--) {
      messages.add(toMessage(rows.get(i)));
    }
    return messages;
  }

  @Override
  public Optional<Message> findMessage(ConversationId id, MessageId messageId) {
    return messagesJpa.findById(messageId.value())
        .filter(row -> row.getConversationId().equals(id.value()))
        .map(this::toMessage);
  }

  @Override
  public Optional<Conversation> findByBotIdAndJid(BotId botId, WhatsappJid jid) {
    return conversationsJpa
        .findByBotIdAndWhatsappJid(botId.value(), jid.value())
        .map(this::toDomain);
  }

  @Override
  public Optional<Conversation> findByBotIdAndKind(BotId botId, ConversationKind kind) {
    return conversationsJpa
        .findPhoneThreadsByKind(botId.value(), kind.name())
        .stream()
        .findFirst()
        .map(this::toDomain);
  }

  @Override
  public List<Conversation> findAllByBotIdAndKind(BotId botId, ConversationKind kind) {
    return conversationsJpa
        .findPhoneThreadsByKind(botId.value(), kind.name())
        .stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public Optional<Conversation> findByBotIdAndReferralCode(BotId botId, String referralCode) {
    if (referralCode == null || referralCode.isBlank()) {
      return Optional.empty();
    }
    return conversationsJpa
        .findByBotIdAndReferralCode(botId.value(), referralCode)
        .map(this::toDomain);
  }

  @Override
  public List<Conversation> findByBotId(BotId botId) {
    return conversationsJpa.findByBotId(botId.value()).stream().map(this::toDomain).toList();
  }

  @Override
  public List<Conversation> findVisibleByBotId(BotId botId) {
    return conversationsJpa.findByBotIdAndHiddenAtIsNull(botId.value()).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public List<Conversation> findPausedByBotId(BotId botId) {
    return conversationsJpa.findByBotIdAndBotPausedAtIsNotNull(botId.value()).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public List<Conversation> findOptedInForDailyReminder(BotId botId) {
    return conversationsJpa.findByBotIdAndDailyReminderOptInTrue(botId.value()).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public List<Conversation> findWithMealPlannerEnabled(BotId botId) {
    return conversationsJpa.findWithMealPlannerEnabled(botId.value()).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  @Transactional
  public Conversation save(Conversation conversation) {
    ConversationJpaEntity row = conversationsJpa.findById(conversation.id().value())
        .orElseGet(() -> new ConversationJpaEntity(
            conversation.id().value(),
            conversation.botId().value(),
            conversation.jid().value(),
            conversation.createdAt()));
    row.setUpdatedAt(conversation.updatedAt());
    row.setBotPausedAt(conversation.botPausedAt().orElse(null));
    row.setPausedByContact(conversation.isPausedByContact());
    row.setDisplayPhone(conversation.displayPhone().orElse(null));
    row.setDailyReminderOptIn(conversation.dailyReminderOptIn());
    row.setDailyReminderOptInAt(conversation.dailyReminderOptInAt().orElse(null));
    row.setLastDailyReminderAt(conversation.lastDailyReminderAt().orElse(null));
    row.setDailyReminderHourLocal(conversation.dailyReminderHourLocal().orElse(null));
    row.setDailyReminderMinuteLocal(conversation.dailyReminderMinuteLocal().orElse(null));
    row.setMarketingOptOut(conversation.isMarketingOptedOut());
    row.setMarketingOptOutAt(conversation.marketingOptOutAt().orElse(null));
    row.setHiddenAt(conversation.hiddenAt().orElse(null));
    row.setReferralCode(conversation.referralCode().orElse(null));
    row.setCompletedOrderCount(conversation.completedOrderCount());
    row.setFirstOrderAt(conversation.firstOrderAt().orElse(null));
    row.setContextCheckpointAt(conversation.contextCheckpointAt().orElse(null));
    row.setOwnerLastReadAt(conversation.ownerLastReadAt().orElse(null));
    row.setLastInboundCallAt(conversation.lastInboundCallAt().orElse(null));
    row.setChannel(conversation.channel().name());
    row.setKind(conversation.kind().name());
    row.setExternalUsername(conversation.externalUsername().orElse(null));
    row.setContactName(conversation.contactName().orElse(null));
    row.setMealPlanner(conversation.mealPlanner().orElse(null));
    row.setCustomerMemory(conversation.customerMemory().orElse(null));
    if (conversation.supervisorNoteChanged()) {
      row.setSupervisorNote(conversation.supervisorNote().orElse(null));
      row.setSupervisorNoteAt(conversation.supervisorNoteAt().orElse(null));
    }
    if (conversation.flagChanged()) {
      row.setFlagReason(conversation.flagReason().orElse(null));
      row.setFlaggedAt(conversation.flaggedAt().orElse(null));
    }
    if (conversation.ownerReadChanged()) {
      row.setOwnerReadAt(conversation.ownerReadAt().orElse(null));
    }
    conversationsJpa.save(row);

    appendMissing(conversation);
    return conversation;
  }

  @Override
  @Transactional
  public void saveOwnerPost(Conversation conversation) {
    String id = conversation.id().value();
    if (conversationsJpa.touchOwner(id, conversation.updatedAt()) == 0) {
      // First contact or promotion of an existing WhatsApp conversation.
      save(conversation);
      return;
    }
    if (conversation.memoryEdited()) {
      conversationsJpa.editOwnerMemory(id, conversation.contextCheckpointAt().orElse(null),
          conversation.customerMemory().orElse(null));
    }
    appendMissing(conversation);
  }

  private void appendMissing(Conversation conversation) {
    Set<String> existingMessageIds = messagesJpa
        .findByConversationIdOrderByCreatedAtAsc(conversation.id().value())
        .stream()
        .map(MessageJpaEntity::getId)
        .collect(Collectors.toCollection(HashSet::new));

    for (Message msg : conversation.messages()) {
      if (existingMessageIds.contains(msg.id().value())) continue;
      MessageJpaEntity messageRow = new MessageJpaEntity(
          msg.id().value(),
          conversation.id().value(),
          msg.role(),
          msg.content(),
          msg.manualReply(),
          msg.deliveryStatus(),
          msg.wabaMessageId().orElse(null),
          msg.createdAt(),
          msg.mediaType().orElse(null),
          msg.mediaMimeType().orElse(null),
          msg.mediaFilename().orElse(null),
          msg.mediaStorageKey().orElse(null));
      messageRow.setOrigin(msg.origin().orElse(null));
      messageRow.setActionCard(msg.actionCard().orElse(null));
      messagesJpa.save(messageRow);
    }
  }

  @Override
  @Transactional
  public void eraseCounterpartData(ConversationId id, Instant at) {
    messagesJpa.deleteAllOfConversation(id.value());
    conversationsJpa.eraseCounterpartData(id.value(), at);
  }

  @Override
  public List<ConversationActivity> findRecentActivity(BotId botId, Instant since, int limit) {
    List<ConversationActivity> out = new ArrayList<>();
    for (Object[] row : conversationsJpa.findRecentActivity(botId.value(), since,
        Math.max(1, limit))) {
      out.add(new ConversationActivity(
          ConversationId.of((String) row[0]),
          WhatsappJid.of((String) row[1]),
          (String) row[2],
          (String) row[3],
          toInstant(row[4]),
          toInstant(row[5]),
          ((Number) row[6]).intValue(),
          Boolean.TRUE.equals(row[7]),
          Boolean.TRUE.equals(row[8])));
    }
    return out;
  }

  /** Native timestamptz columns come back as java.sql.Timestamp or Instant depending on the
   *  driver/Hibernate version; accept both. */
  private static Instant toInstant(Object value) {
    if (value == null) return null;
    if (value instanceof Instant i) return i;
    if (value instanceof java.sql.Timestamp ts) return ts.toInstant();
    if (value instanceof java.time.OffsetDateTime odt) return odt.toInstant();
    throw new IllegalStateException("unexpected timestamp type " + value.getClass());
  }

  @Override
  public void checkpointAndMarkRead(ConversationId id, Instant at) {
    if (id == null || at == null) {
      return;
    }
    conversationsJpa.checkpointAndMarkRead(id.value(), at);
  }

  @Override
  @Transactional
  public void markOwnerRead(ConversationId id, Instant at) {
    if (id == null || at == null) {
      return;
    }
    conversationsJpa.findById(id.value()).ifPresent(row -> {
      row.setOwnerLastReadAt(at);
      conversationsJpa.save(row);
    });
  }

  @Override
  public void clearSupervisorNote(ConversationId id, Instant noteAt) {
    if (id == null || noteAt == null) {
      return;
    }
    conversationsJpa.clearSupervisorNote(id.value(), noteAt);
  }

  @Override
  public void markDashboardRead(ConversationId id, Instant at) {
    conversationsJpa.markDashboardRead(id.value(), at);
  }

  @Override
  public boolean claimOwnerGreeting(ConversationId id, Instant at) {
    return conversationsJpa.claimOwnerGreeting(id.value(), at) == 1;
  }

  @Override
  public Set<BotId> findBotsWithStartedOwnerThread(List<BotId> botIds) {
    if (botIds.isEmpty()) {
      return Set.of();
    }
    return conversationsJpa
        .findBotsWithStartedOwnerThread(botIds.stream().map(BotId::value).toList()).stream()
        .map(BotId::of)
        .collect(Collectors.toSet());
  }

  @Override
  public Map<BotId, Integer> countOwnerUnread(List<BotId> botIds) {
    if (botIds.isEmpty()) {
      return Map.of();
    }
    Map<BotId, Integer> unread = new HashMap<>();
    for (Object[] row : conversationsJpa.countOwnerUnread(
        botIds.stream().map(BotId::value).toList())) {
      unread.put(BotId.of((String) row[0]), ((Number) row[1]).intValue());
    }
    return unread;
  }

  @Override
  public List<String> lockCustomerVersions(BotId botId) {
    return conversationsJpa.lockCustomerVersions(botId.value(), null);
  }

  @Override
  public Optional<String> lockCustomerVersion(BotId botId, ConversationId target) {
    return conversationsJpa.lockCustomerVersions(botId.value(), target.value()).stream().findFirst();
  }

  @Override
  public int deleteCustomers(BotId botId) {
    return conversationsJpa.deleteCustomers(botId.value());
  }

  @Override
  public void deleteAllByBotId(BotId botId) {
    conversationsJpa.deleteByBotId(botId.value());
  }

  @Override
  @Transactional
  public void attachWabaMessageId(MessageId messageId, String wabaMessageId) {
    if (messageId == null || wabaMessageId == null || wabaMessageId.isBlank()) {
      return;
    }
    messagesJpa.findById(messageId.value()).ifPresent(row -> {
      row.setWabaMessageId(wabaMessageId);
      messagesJpa.save(row);
    });
  }

  @Override
  @Transactional
  public void markMessageFailed(MessageId messageId, String failureReason) {
    if (messageId == null) {
      return;
    }
    messagesJpa.findById(messageId.value()).ifPresent(row -> {
      row.setDeliveryStatus(MessageDeliveryStatus.FAILED);
      if (failureReason != null && !failureReason.isBlank()) {
        row.setFailureReason(failureReason);
      }
      messagesJpa.save(row);
    });
  }

  @Override
  @Transactional
  public void updateDeliveryStatusByWabaMessageId(
      String wabaMessageId, MessageDeliveryStatus status, String failureReason) {
    if (wabaMessageId == null || wabaMessageId.isBlank() || status == null) {
      return;
    }
    messagesJpa.findByWabaMessageId(wabaMessageId).ifPresent(row -> {
      if (!shouldUpgrade(row.getDeliveryStatus(), status)) {
        return;
      }
      row.setDeliveryStatus(status);
      if (status == MessageDeliveryStatus.FAILED && failureReason != null && !failureReason.isBlank()) {
        row.setFailureReason(failureReason);
      }
      messagesJpa.save(row);
    });
  }

  /** Status events can arrive out of order (read before delivered, late sent after delivered).
   *  Keep the highest-progress state we have seen so the UI never appears to regress. FAILED is
   *  terminal in either direction — we record it whenever it arrives. */
  private static boolean shouldUpgrade(MessageDeliveryStatus current, MessageDeliveryStatus next) {
    if (current == next) return false;
    if (next == MessageDeliveryStatus.FAILED || current == MessageDeliveryStatus.FAILED) {
      return next == MessageDeliveryStatus.FAILED;
    }
    return rank(next) > rank(current);
  }

  private static int rank(MessageDeliveryStatus status) {
    return switch (status) {
      case SENT -> 0;
      case DELIVERED -> 1;
      case READ -> 2;
      case FAILED -> -1;
    };
  }

  private Conversation toDomain(ConversationJpaEntity row) {
    List<MessageJpaEntity> messageRows =
        messagesJpa.findByConversationIdOrderByCreatedAtAsc(row.getId());
    List<Message> messages = messageRows.stream().map(this::toMessage).toList();
    Conversation conv = Conversation.rehydrate(
        ConversationId.of(row.getId()),
        BotId.of(row.getBotId()),
        WhatsappJid.of(row.getWhatsappJid()),
        row.getCreatedAt(),
        row.getUpdatedAt(),
        row.getBotPausedAt(),
        row.getDisplayPhone(),
        row.isDailyReminderOptIn(),
        row.getDailyReminderOptInAt(),
        row.getLastDailyReminderAt(),
        row.getDailyReminderHourLocal(),
        row.getDailyReminderMinuteLocal(),
        row.isMarketingOptOut(),
        row.getMarketingOptOutAt(),
        row.getHiddenAt(),
        row.getReferralCode(),
        row.getCompletedOrderCount(),
        row.getFirstOrderAt(),
        row.getContextCheckpointAt(),
        row.getOwnerLastReadAt(),
        messages);
    // Set post-rehydrate (keeps rehydrate's signature stable, like Bot's later-added fields).
    conv.setChannel(ConversationChannel.fromString(row.getChannel()));
    conv.setKind(ConversationKind.fromString(row.getKind()));
    conv.setExternalUsername(row.getExternalUsername());
    conv.setContactName(row.getContactName());
    conv.setMealPlanner(row.getMealPlanner());
    conv.setCustomerMemory(row.getCustomerMemory());
    conv.setLastInboundCallAt(row.getLastInboundCallAt());
    conv.setPausedByContact(row.isPausedByContact());
    conv.restoreSupervisorState(row.getSupervisorNote(), row.getSupervisorNoteAt(),
        row.getFlagReason(), row.getFlaggedAt(), row.getOwnerReadAt());
    return conv;
  }

  private Message toMessage(MessageJpaEntity m) {
    return Message.rehydrate(
        MessageId.of(m.getId()),
        ConversationId.of(m.getConversationId()),
        m.getRole(),
        m.getContent(),
        m.getCreatedAt(),
        m.isManualReply(),
        m.getDeliveryStatus() == null ? MessageDeliveryStatus.SENT : m.getDeliveryStatus(),
        m.getWabaMessageId(),
        m.getFailureReason(),
        m.getMediaType(),
        m.getMediaMimeType(),
        m.getMediaFilename(),
        m.getMediaStorageKey())
        .withOrigin(m.getOrigin())
        .withActionCard(m.getActionCard());
  }

  @Override
  @Transactional
  public void clearManagerMemory(ConversationId id) {
    conversationsJpa.clearManagerMemory(id.value());
  }
}
