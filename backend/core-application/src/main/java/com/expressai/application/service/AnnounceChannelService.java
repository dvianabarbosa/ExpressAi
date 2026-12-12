package com.expressai.application.service;

import com.expressai.application.port.in.AnnounceChannelUseCase;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.application.service.support.OwnerThreadCopy;
import com.expressai.application.service.support.OwnerThreads;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.Connection;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

/** Posts the fixed move-in line to the dashboard owner thread, with no model call. */
@Service
public final class AnnounceChannelService implements AnnounceChannelUseCase {

  private static final Logger log = System.getLogger(AnnounceChannelService.class.getName());

  private final OwnerThreads ownerThreads;
  private final OwnerThreadMessenger messenger;
  private final Clock clock;

  public AnnounceChannelService(
      OwnerThreads ownerThreads, OwnerThreadMessenger messenger, Clock clock) {
    this.ownerThreads = Objects.requireNonNull(ownerThreads, "ownerThreads");
    this.messenger = Objects.requireNonNull(messenger, "messenger");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public void announce(Bot bot, Set<Connection> connected) {
    if (connected == null || connected.isEmpty()) return;
    try {
      messenger.post(bot, ownerThreads.open(bot),
          OwnerThreadCopy.movedIn(bot.language(), connected), clock.now(), true);
    } catch (RuntimeException ex) {
      // The connection is already made: the line is a courtesy, never a reason to fail that.
      log.log(Level.WARNING, "[announce-channel] failed for bot " + bot.id().value()
          + " connected " + connected + ": " + ex.getClass().getSimpleName());
    }
  }
}
