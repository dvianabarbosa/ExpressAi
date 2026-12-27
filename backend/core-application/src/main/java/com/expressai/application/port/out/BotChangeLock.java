package com.expressai.application.port.out;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import java.util.function.Supplier;

/** Runs a read-check-write on one bot as a single transaction, one at a time per bot. The supplier
 *  must load the bot itself, and must only touch the database: external calls go after it. */
@FunctionalInterface
public interface BotChangeLock {
  Bot during(BotId bot, Supplier<Bot> change);
}
