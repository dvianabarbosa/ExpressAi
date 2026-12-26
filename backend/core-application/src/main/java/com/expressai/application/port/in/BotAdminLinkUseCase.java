package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;

/** Dashboard side of the per-bot admin-link handshake: mint a short-lived code the owner texts
 *  to THIS bot; read the bot's link state (including WhatsApp and platform email prerequisites, so the UI can
 *  explain what is missing before a code is ever texted); unlink. Every call is authorized
 *  against the bot's owner. The bot side (staging on code match) lives in the WhatsApp ingest
 *  path; the email side in {@code ConfirmOwnerLinkUseCase}. */
public interface BotAdminLinkUseCase {

  MintedCode mint(UserId userId, BotId botId);

  LinkStatus status(UserId userId, BotId botId);

  void unlink(UserId userId, BotId botId);

  /** Makes the admin agent forget the bot's OWNER_ADMIN thread: checkpoints its AI context (the
   *  bubbles stay in the database) and declines all pending proposals on that phone thread. */
  void resetContext(UserId userId, BotId botId);

  record MintedCode(String code, Instant expiresAt) {}

  /** {@code maskedPhone}/{@code verifiedAt} are null when not linked. The full number is never
   *  returned. The other fields describe the prerequisites for minting a code. */
  record LinkStatus(
      boolean linked,
      String maskedPhone,
      Instant verifiedAt,
      boolean whatsappConnected,
      boolean relayOnly,
      boolean confirmationEmailAvailable) {}
}
