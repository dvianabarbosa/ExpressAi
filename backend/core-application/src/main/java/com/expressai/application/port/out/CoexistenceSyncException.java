package com.expressai.application.port.out;

/** Meta refused or failed a coexistence data-sync request; the message is owner-readable. */
public class CoexistenceSyncException extends RuntimeException {
  public CoexistenceSyncException(String message, Throwable cause) {
    super(message, cause);
  }
}
