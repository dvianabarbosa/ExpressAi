package com.expressai.application.service;

import com.expressai.application.port.in.GetBroadcastReportUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.BroadcastRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Broadcast;
import com.expressai.domain.entity.BroadcastRecipient;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Read-side service for the announcement report: lists a bot's campaigns and resolves the
 *  per-recipient delivery status into operator-friendly rows. */
@Service
public final class GetBroadcastReportService implements GetBroadcastReportUseCase {

  private final BotRepository bots;
  private final BroadcastRepository broadcasts;
  private final ConversationRepository conversations;

  public GetBroadcastReportService(
      BotRepository bots, BroadcastRepository broadcasts, ConversationRepository conversations) {
    this.bots = Objects.requireNonNull(bots);
    this.broadcasts = Objects.requireNonNull(broadcasts);
    this.conversations = Objects.requireNonNull(conversations);
  }

  @Override
  public List<Summary> list(UserId requesterId, BotId botId) {
    requireOwnedBot(requesterId, botId);
    return broadcasts.findByBotId(botId).stream().map(GetBroadcastReportService::toSummary).toList();
  }

  @Override
  public Report report(UserId requesterId, BotId botId, BroadcastId broadcastId) {
    requireOwnedBot(requesterId, botId);
    Broadcast broadcast = broadcasts.findById(broadcastId)
        .orElseThrow(() -> new NoSuchElementException("broadcast not found: " + broadcastId.value()));
    if (!broadcast.botId().equals(botId)) {
      throw new NoSuchElementException("broadcast not found: " + broadcastId.value());
    }
    Broadcast.Totals t = broadcast.totals();
    List<RecipientRow> rows = broadcast.recipients().stream().map(this::toRow).toList();
    return new Report(
        broadcast.id().value(), broadcast.templateName(), broadcast.language(),
        broadcast.createdAt(), t.total(), t.sent(), t.delivered(), t.read(), t.failed(), rows);
  }

  private Bot requireOwnedBot(UserId requesterId, BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    return bot;
  }

  private static Summary toSummary(Broadcast b) {
    Broadcast.Totals t = b.totals();
    return new Summary(
        b.id().value(), b.templateName(), b.language(), b.createdAt(),
        t.total(), t.sent(), t.delivered(), t.read(), t.failed());
  }

  private RecipientRow toRow(BroadcastRecipient r) {
    String label = conversations.findById(r.conversationId())
        .map(c -> c.displayPhone().orElseGet(() -> c.jid().toE164().value()))
        .orElseGet(() -> r.jid().toE164().value());
    return new RecipientRow(
        r.conversationId().value(), label, r.status().name(), r.failureReason().orElse(null));
  }
}
