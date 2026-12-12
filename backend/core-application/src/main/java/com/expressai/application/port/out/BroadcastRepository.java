package com.expressai.application.port.out;

import com.expressai.domain.entity.Broadcast;
import com.expressai.domain.enums.MessageDeliveryStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.BroadcastRecipientId;
import java.util.List;
import java.util.Optional;

/** Persistence port for {@link Broadcast} announcement campaigns and their per-recipient rows. */
public interface BroadcastRepository {

  /** Upserts the campaign header and inserts any not-yet-persisted recipients. */
  Broadcast save(Broadcast broadcast);

  Optional<Broadcast> findById(BroadcastId id);

  /** Campaigns for a bot, most recent first. */
  List<Broadcast> findByBotId(BotId botId);

  /** Removes the campaign and all of its recipient rows. No-op if the campaign does not exist. */
  void delete(BroadcastId id);

  /** Correlates the gateway's {@code wamid} to a recipient once the template send returns. */
  void attachRecipientWabaMessageId(BroadcastRecipientId id, String wabaMessageId);

  /** Marks a recipient FAILED when the synchronous send throws. */
  void markRecipientFailed(BroadcastRecipientId id, String failureReason);

  /** Advances a recipient's status from a delivery-status webhook, keyed by {@code wamid}.
   *  No-ops when the wamid is not a campaign recipient (it may be an ordinary message). Never
   *  regresses a higher-progress status. */
  void updateRecipientStatusByWabaMessageId(
      String wabaMessageId, MessageDeliveryStatus status, String failureReason);
}
