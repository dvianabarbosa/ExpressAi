package com.expressai.application.port.out;

import com.expressai.domain.entity.Integration.ImapCredentials;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Reads a bot's mailbox. Provider-agnostic: refs and watermarks are opaque strings the adapter
 *  packs for itself (IMAP: {@code uidvalidity:uid}); a future Gmail API adapter would pack a
 *  message id and a historyId. Threading identity is the RFC Message-ID header, never the UID
 *  (spec 2026-09-01-owner-mailbox-reading). */
public interface MailReaderGateway {

  /** All fields nullable; null = unconstrained. */
  record MailQuery(String freeText, String from, String subject, Instant since) {}

  record MessageHeader(String ref, String messageId, String from, String subject, Instant receivedAt) {}

  record MessageBody(MessageHeader header, String text, boolean truncated) {}

  /** {@code referencedIds}: every Message-ID in In-Reply-To and References, deduplicated. */
  record ReplyHeader(String ref, String messageId, String from, String subject,
      Instant receivedAt, List<String> referencedIds) {}

  record SinceResult(List<ReplyHeader> headers, String newWatermark) {}

  /** Newest-first, at most {@code limit}. */
  List<MessageHeader> search(ImapCredentials creds, MailQuery query, int limit);

  /** Empty when the ref is stale (e.g. UIDVALIDITY changed) or the message is gone. */
  Optional<MessageBody> fetch(ImapCredentials creds, String ref, int maxChars);

  /** Messages after the watermark. A null or invalidated watermark returns NO messages and a
   *  fresh watermark at the mailbox's current end — never a historical re-scan. */
  SinceResult since(ImapCredentials creds, String watermark, int limit);

  /** Opens and closes an authenticated connection + INBOX. Throws MailReadException on failure. */
  void verifyConnection(ImapCredentials creds);

  class MailReadException extends RuntimeException {
    public MailReadException(String message, Throwable cause) { super(message, cause); }
  }
}
