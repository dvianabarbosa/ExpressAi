package com.expressai.application.port.out;

import com.expressai.domain.entity.BotContact;
import com.expressai.domain.id.BotId;
import com.expressai.domain.valuetype.E164Phone;
import java.util.List;
import java.util.Optional;

/** The per-bot contact directory (spec 2026-09-09-muted-contacts). Keyed by
 *  {@code (bot_id, phone)}; {@link #save} is an upsert on that key. */
public interface BotContactRepository {

  /** Every row of the bot, muted first, then by name (rows without a name last), then phone. */
  List<BotContact> findByBotId(BotId botId);

  Optional<BotContact> find(BotId botId, E164Phone phone);

  /** For comparing the approved contact and applying its change in one transaction. */
  Optional<BotContact> findForUpdate(BotId botId, E164Phone phone);

  /** The ingest guard's one lookup per inbound message: true iff a row exists and is muted. */
  boolean isMuted(BotId botId, E164Phone phone);

  void save(BotContact contact);

  /** No-op when there is no such row. */
  void delete(BotId botId, E164Phone phone);

  int countByBotId(BotId botId);
}
