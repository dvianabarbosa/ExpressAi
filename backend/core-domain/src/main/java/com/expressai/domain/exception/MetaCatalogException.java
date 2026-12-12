package com.expressai.domain.exception;

/** A Meta Graph catalog call failed. {@code metaCode} is Graph's numeric error code as a string
 *  (null when the failure was not a Graph error body). The message is Meta's own, because that is
 *  the useful part for the owner reading it in the dashboard. */
public final class MetaCatalogException extends RuntimeException {
  private final String metaCode;

  public MetaCatalogException(String message, String metaCode) {
    super(message);
    this.metaCode = metaCode;
  }

  public String metaCode() { return metaCode; }
}
