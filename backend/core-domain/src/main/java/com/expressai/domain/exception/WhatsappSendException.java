package com.expressai.domain.exception;

/** Meta's Cloud API refused (or failed) a send. {@code metaCode} is the Graph error code when the
 *  response carried one (131026 undeliverable, 132001 template missing, …); {@code httpStatus} is
 *  0 for transport failures (timeouts, connection resets). The message never carries the payload. */
public final class WhatsappSendException extends RuntimeException {

  private final int httpStatus;
  private final Integer metaCode;

  public WhatsappSendException(int httpStatus, Integer metaCode, String message, Throwable cause) {
    super(message, cause);
    this.httpStatus = httpStatus;
    this.metaCode = metaCode;
  }

  public int httpStatus() { return httpStatus; }
  public Integer metaCode() { return metaCode; }
}
