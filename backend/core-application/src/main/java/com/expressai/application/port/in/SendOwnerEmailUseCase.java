package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Sends an email on the owner's explicit, YES-confirmed instruction, through the bot's
 *  connected transport (Gmail or SMTP). Owner-initiated: skips the recipient allowlist, keeps
 *  the 20/day cap (spec 2026-08-29 §4). */
public interface SendOwnerEmailUseCase {

  Result send(Command command);

  /**
   * @param inReplyTo the Message-ID this send replies to, or {@code null} for a fresh message
   * @param references the accumulated References chain, or {@code null} for a fresh message
   */
  record Command(
      UserId requesterId, BotId botId, String to, String subject, String body,
      String inReplyTo, String references) {
    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }

    /** Convenience constructor for a fresh (non-reply) email. */
    public Command(UserId requesterId, BotId botId, String to, String subject, String body) {
      this(requesterId, botId, to, subject, body, null, null);
    }
  }

  /**
   * {@code sent=false} carries a human-readable reason — guardrail denial or no transport.
   * {@code messageId} is the sent message's Message-ID when sent via SMTP; {@code null} when
   * not sent, or sent via Gmail.
   */
  record Result(boolean sent, String detail, String messageId) {

    /** Convenience constructor for a result with no Message-ID (not sent, or sent via Gmail). */
    public Result(boolean sent, String detail) {
      this(sent, detail, null);
    }
  }
}
