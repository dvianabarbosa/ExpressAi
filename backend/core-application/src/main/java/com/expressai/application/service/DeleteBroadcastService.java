package com.expressai.application.service;

import com.expressai.application.port.in.DeleteBroadcastUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.BroadcastRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Broadcast;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.UserId;
import java.util.NoSuchElementException;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Deletes an announcement campaign after verifying the requester owns the bot and the campaign
 *  belongs to it. */
@Service
public final class DeleteBroadcastService implements DeleteBroadcastUseCase {

  private final BotRepository bots;
  private final BroadcastRepository broadcasts;

  public DeleteBroadcastService(BotRepository bots, BroadcastRepository broadcasts) {
    this.bots = Objects.requireNonNull(bots);
    this.broadcasts = Objects.requireNonNull(broadcasts);
  }

  @Override
  public void delete(UserId requesterId, BotId botId, BroadcastId broadcastId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    Broadcast broadcast = broadcasts.findById(broadcastId)
        .orElseThrow(() -> new NoSuchElementException("broadcast not found: " + broadcastId.value()));
    if (!broadcast.botId().equals(botId)) {
      throw new NoSuchElementException("broadcast not found: " + broadcastId.value());
    }
    broadcasts.delete(broadcastId);
  }
}
