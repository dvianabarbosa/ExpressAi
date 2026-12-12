package com.expressai.application.port.out;

/**
 * Idempotency store for incoming WhatsApp message IDs. Prevents re-processing on retries
 * and prevents looping when the bot's own outgoing message echoes back in {@code MESSAGES_UPSERT}.
 */
public interface ProcessedMessageStore {

  /** @return true if {@code messageId} was newly recorded; false if it had already been seen. */
  boolean recordIfAbsent(String messageId);
}
