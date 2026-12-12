package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.UserId;

/** Removes an announcement campaign and its per-recipient report rows. Deleting the report does not
 *  recall the already-sent WhatsApp messages; it only discards the local delivery record. */
public interface DeleteBroadcastUseCase {

  void delete(UserId requesterId, BotId botId, BroadcastId broadcastId);
}
