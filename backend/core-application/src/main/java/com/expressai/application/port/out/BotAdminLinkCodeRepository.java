package com.expressai.application.port.out;

import com.expressai.domain.id.BotId;
import java.time.Instant;
import java.util.Optional;

/** Persistence for the per-bot admin-link handshake: one live code per BOT, replaced on
 *  regenerate. Expiry is data ({@code expires_at}); "active" means not yet expired at lookup.
 *
 *  <p>The same row carries the email-confirmation half: on code match the ingest path stages
 *  the sender's number plus a hashed one-time token, and only presenting that token (from the
 *  email link) completes the link. One pending confirmation per bot — staging again replaces
 *  it, and a fresh mint ({@code put}) clears it. */
public interface BotAdminLinkCodeRepository {

  /** Inserts or replaces the bot's live code. Clears any pending confirmation. */
  void put(BotId botId, String code, Instant expiresAt);

  /** Whether THIS bot's code is unexpired and exactly {@code code}. Scoped to the bot because
   *  codes are not unique across bots: a global lookup matched two rows whenever two bots held
   *  the same live code (security review 2026-11-02). */
  boolean isActiveCode(BotId botId, String code, Instant now);

  /** Expires the bot's code once its confirmation email is out, so the code works exactly once:
   *  a second sender can no longer replace the staged phone and kill the owner's emailed link.
   *  The pending confirmation is left intact. */
  void consumeCode(BotId botId, Instant now);

  /** Stages (or replaces) the email confirmation on the bot's live code row: the phone that
   *  texted the code and the SHA-256 hex of the emailed token. */
  void putPending(BotId botId, String phoneDigits, String tokenHash, Instant confirmExpiresAt);

  /** The unexpired pending confirmation matching this token hash, if any. */
  Optional<PendingConfirmation> findPendingByTokenHash(String tokenHash, Instant now);

  boolean consumePending(PendingConfirmation pending, String tokenHash, Instant now);

  void delete(BotId botId);

  record PendingConfirmation(BotId botId, String phoneDigits) {}
}
