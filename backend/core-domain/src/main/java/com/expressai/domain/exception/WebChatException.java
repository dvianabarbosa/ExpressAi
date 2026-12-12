package com.expressai.domain.exception;

/** A web chat relay call that cannot proceed (spec 2026-09-25-web-chat-relay-design §2). Maps to
 *  404 / 410 / 429 / 503 by {@link Reason}. */
public final class WebChatException extends RuntimeException {

  public enum Reason {
    /** No such session for this bot. */
    NOT_FOUND,
    /** The visitor has been silent longer than {@code WebChatSession.IDLE_LIMIT}. */
    EXPIRED,
    /** Per-session or per-bot cap reached. */
    RATE_LIMITED,
    /** The bot has no WhatsApp number, verified admin phone, or admin thread to relay to. */
    UNAVAILABLE
  }

  private final Reason reason;

  public WebChatException(Reason reason, String message) {
    super(message);
    this.reason = reason;
  }

  public Reason reason() {
    return reason;
  }
}
