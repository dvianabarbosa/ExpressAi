package com.expressai.application.service;

import com.expressai.application.port.in.OwnerThreadUseCase;
import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.application.port.out.PendingAiTurnRepository;
import com.expressai.application.service.support.OwnerThreadCopy;
import com.expressai.application.service.support.OwnerThreads;
import com.expressai.application.whatsapp.BurstTail;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.enums.ActionCard;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class OwnerThreadService implements OwnerThreadUseCase {

  static final int PAGE = 100;
  static final int PROPOSAL_WINDOW = 20;
  /** Past this, an unanswered message means the turn was lost, not that it is still running. */
  static final Duration WORKING_LIMIT = Duration.ofMinutes(5);

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final OwnerThreads threads;
  private final PendingAiTurnRepository pendingTurns;
  private final AssistantProposalRepository proposals;
  private final OwnerActionLogRepository actionLog;
  private final OwnerThreadMessenger messenger;
  private final IdGenerator ids;
  private final Clock clock;
  private final Duration burstIdle;
  private final Duration burstMax;

  public OwnerThreadService(
      BotRepository bots,
      ConversationRepository conversations,
      OwnerThreads threads,
      PendingAiTurnRepository pendingTurns,
      AssistantProposalRepository proposals,
      OwnerActionLogRepository actionLog,
      OwnerThreadMessenger messenger,
      IdGenerator ids,
      Clock clock,
      @Value("${expressai.text.burst-idle-seconds:3}") long burstIdleSeconds,
      @Value("${expressai.text.burst-max-seconds:12}") long burstMaxSeconds) {
    this.bots = Objects.requireNonNull(bots);
    this.conversations = Objects.requireNonNull(conversations);
    this.threads = Objects.requireNonNull(threads);
    this.pendingTurns = Objects.requireNonNull(pendingTurns);
    this.proposals = Objects.requireNonNull(proposals);
    this.actionLog = Objects.requireNonNull(actionLog);
    this.messenger = Objects.requireNonNull(messenger);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
    this.burstIdle = Duration.ofSeconds(burstIdleSeconds);
    this.burstMax = Duration.ofSeconds(burstMaxSeconds);
  }

  @Override
  public View view(UserId userId, BotId botId, String after) {
    Bot bot = owned(userId, botId);
    Conversation thread = threads.open(bot);
    greetIfNew(bot, thread);
    List<Message> all = thread.messages();
    List<Message> page = page(all, after);
    Instant readAt = thread.ownerReadAt().orElse(Instant.MIN);
    int unread = (int) all.stream()
        .filter(m -> m.role() == MessageRole.ASSISTANT && m.createdAt().isAfter(readAt))
        .count();
    Instant checkpointed = clock.now().minus(WORKING_LIMIT);
    BurstTail.Turn tail = BurstTail.split(thread.recentMessagesForAiContext(PAGE));
    boolean working = tail.text() != null && tail.consumedThrough().isAfter(checkpointed);
    return new View(thread.id().value(), page,
        proposals.findRecentByThread(thread.id(), PROPOSAL_WINDOW), unread, working,
        bot.supervisorBriefEmail(), bot.supervisorUrgentEmail());
  }

  /** The first open of an empty thread for an assistant on no channel: one fixed greeting with
   *  the WhatsApp card, no model call, already read. The claim is a compare-and-set, so two tabs
   *  opening at once post one greeting, and a reset never earns a second. */
  private void greetIfNew(Bot bot, Conversation thread) {
    if (!thread.messages().isEmpty() || bot.hasConnectedChannel()) {
      return;
    }
    Instant now = clock.now();
    if (!conversations.claimOwnerGreeting(thread.id(), now)) {
      return;
    }
    thread.markOwnerRead(now);
    messenger.post(bot, thread, OwnerThreadCopy.greeting(bot.language(), bot.name()), now, true,
        ActionCard.CONNECT_WHATSAPP);
  }

  private static List<Message> page(List<Message> all, String after) {
    if (after != null && !after.isBlank()) {
      for (int i = all.size() - 1; i >= 0; i--) {
        if (all.get(i).id().value().equals(after)) {
          return all.subList(i + 1, all.size());
        }
      }
    }
    return all.subList(Math.max(0, all.size() - PAGE), all.size());
  }

  @Override
  public Message send(UserId userId, BotId botId, String text) {
    Bot bot = owned(userId, botId);
    String trimmed = text == null ? "" : text.strip();
    if (trimmed.isEmpty()) {
      throw new IllegalArgumentException("message must not be blank");
    }
    if (trimmed.length() > MESSAGE_MAX_LENGTH) {
      throw new IllegalArgumentException(
          "message must be " + MESSAGE_MAX_LENGTH + " characters or fewer");
    }
    Conversation thread = threads.open(bot);
    Instant now = clock.now();
    if (trimmed.startsWith("/clear ")) {
      boolean confirmed = DashboardTools.confirmsClear(bot, thread, trimmed,
          proposals.findPendingByThread(thread.id()), now);
      Message typed = thread.appendUserMessage(MessageId.of(ids.newId()), trimmed, now,
          confirmed ? MessageOrigin.DELETE_NAME : null);
      conversations.saveOwnerPost(thread);
      messenger.post(bot, thread, DashboardTools.confirmationMessage(bot, confirmed), now, false);
      return typed;
    }
    Message message = thread.appendUserMessage(MessageId.of(ids.newId()), trimmed, now);
    conversations.save(thread);
    pendingTurns.enqueue(thread.id(), bot.id(), now, burstIdle, burstMax);
    return message;
  }

  @Override
  public void markRead(UserId userId, BotId botId) {
    Bot bot = owned(userId, botId);
    threads.find(bot)
        .ifPresent(thread -> conversations.markDashboardRead(thread.id(), clock.now()));
  }

  @Override
  public void reset(UserId userId, BotId botId) {
    Bot bot = owned(userId, botId);
    Conversation thread = threads.open(bot);
    Instant now = clock.now();
    for (AssistantProposal proposal : proposals.findPendingByThread(thread.id())) {
      if (proposals.decide(proposal.id(), AssistantProposal.Status.CANCELLED, now)) {
        actionLog.append(new OwnerActionRecord(ids.newId(), thread.id(), proposal.kind().tool(),
            proposal.summary(), OwnerActionRecord.Status.CANCELLED, "conversation reset", now));
      }
    }
    thread.resetAiContext(now);
    conversations.save(thread);
  }

  @Override
  public void chooseEmails(UserId userId, BotId botId, boolean brief, boolean urgent) {
    Bot bot = owned(userId, botId);
    bot.chooseSupervisorEmails(brief, urgent, clock.now());
    bots.save(bot);
  }

  private Bot owned(UserId userId, BotId botId) {
    return bots.findById(botId)
        .filter(bot -> bot.ownerId().equals(userId))
        .orElseThrow(() -> new BotNotFoundException(botId));
  }
}
