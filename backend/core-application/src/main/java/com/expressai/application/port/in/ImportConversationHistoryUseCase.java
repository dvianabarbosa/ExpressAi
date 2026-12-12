package com.expressai.application.port.in;

import java.time.Instant;
import java.util.List;

/**
 * Backfills the one-time {@code history} Coexistence webhook (up to ~6 months of one-to-one chats,
 * delivered minutes after onboarding) into our {@code Conversation}/{@code Message} store so the
 * panel isn't empty for a newly onboarded number. Inbound customer messages become
 * {@link com.expressai.domain.enums.MessageRole#USER}; messages the business/owner sent become
 * {@link com.expressai.domain.enums.MessageRole#OWNER}. Idempotent per message via the shared
 * {@code ProcessedMessageStore} (deduped by wamid), so a redelivered history batch is safe.
 */
public interface ImportConversationHistoryUseCase {

  Result importHistory(Command command);

  record Result(int imported, int skipped) {}

  /**
   * @param phoneNumberId the bot's WABA phone-number-id (webhook {@code metadata.phone_number_id})
   * @param messages the flattened history messages, ideally in chronological order
   */
  record Command(String phoneNumberId, List<HistoryMessage> messages) {

    public Command {
      messages = messages == null ? List.of() : List.copyOf(messages);
    }
  }

  /**
   * @param waId the conversation counterpart (the customer's wa_id)
   * @param wamid the message's id, for idempotency
   * @param fromBusiness true when the business/owner sent it (→ OWNER); false for an inbound (→ USER)
   * @param content the message text (blank/media-only messages are skipped by the service)
   * @param timestamp when the message was originally sent
   */
  record HistoryMessage(
      String waId, String wamid, boolean fromBusiness, String content, Instant timestamp) {}
}
