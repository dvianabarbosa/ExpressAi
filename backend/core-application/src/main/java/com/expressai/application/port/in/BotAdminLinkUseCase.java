package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;

/** Dashboard side of the per-bot admin-link handshake: mint a short-lived code the owner texts
 *  to THIS bot; read the bot's link state (including the email prerequisites, so the UI can
 *  explain what is missing before a code is ever texted); unlink. Every call is authorized
 *  against the bot's owner. The bot side (staging on code match) lives in the WhatsApp ingest
 *  path; the email side in {@code ConfirmOwnerLinkUseCase}. */
public interface BotAdminLinkUseCase {

  MintedCode mint(UserId userId, BotId botId);

  LinkStatus status(UserId userId, BotId botId);

  void unlink(UserId userId, BotId botId);

  /** Makes the admin agent forget the bot's OWNER_ADMIN thread: checkpoints its AI context (the
   *  bubbles stay in the database, they are simply no longer replayed to the model) and cancels,
   *  on the action ledger, any YES-gated action still pending there — a stale "reply YES" must
   *  not outlive the context the owner can no longer see. A no-op when the bot has no admin
   *  thread yet. The chat-side twin is the owner texting {@code /reset} to the bot. */
  void resetContext(UserId userId, BotId botId);

  record MintedCode(String code, Instant expiresAt) {}

  /** {@code maskedPhone}/{@code verifiedAt} are null when not linked. The full number is never
   *  returned. {@code emailTransportConnected} (an enabled Gmail or SMTP integration on this
   *  bot) and {@code notificationEmailSet} are the two prerequisites the handshake's
   *  confirmation email depends on. */
  record LinkStatus(
      boolean linked,
      String maskedPhone,
      Instant verifiedAt,
      boolean emailTransportConnected,
      boolean notificationEmailSet) {}
}
