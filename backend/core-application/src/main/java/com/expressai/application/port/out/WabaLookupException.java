package com.expressai.application.port.out;

/** Meta refused or did not answer a WABA read; the message is Meta's own wording when it gave one. */
public class WabaLookupException extends RuntimeException {
  public WabaLookupException(String message, Throwable cause) {
    super(message, cause);
  }
}
