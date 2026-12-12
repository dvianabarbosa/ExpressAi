package com.expressai.domain.exception;

/** A public-API template send that cannot (or must not) go out. {@link Code} carries the wire
 *  {@code code} and the HTTP meaning API callers rely on: 4xx are permanent,
 *  {@code UNAVAILABLE} is retryable. */
public final class TemplateMessageException extends RuntimeException {

  public enum Code {
    INVALID_RECIPIENT("invalid_recipient", 422),
    TEMPLATE_NOT_FOUND("template_not_found", 422),
    INVALID_PARAMS("invalid_params", 422),
    IDEMPOTENCY_KEY_REUSE("idempotency_key_reuse", 422),
    RATE_LIMITED("rate_limited", 429),
    UNAVAILABLE("unavailable", 503);

    private final String wire;
    private final int status;

    Code(String wire, int status) {
      this.wire = wire;
      this.status = status;
    }

    public String wire() { return wire; }
    public int status() { return status; }
  }

  private final Code code;

  public TemplateMessageException(Code code, String message) {
    super(message);
    this.code = code;
  }

  public TemplateMessageException(Code code, String message, Throwable cause) {
    super(message, cause);
    this.code = code;
  }

  public Code code() { return code; }
}
