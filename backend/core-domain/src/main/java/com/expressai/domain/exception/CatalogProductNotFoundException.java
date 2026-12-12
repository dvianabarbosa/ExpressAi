package com.expressai.domain.exception;

public final class CatalogProductNotFoundException extends RuntimeException {
  public CatalogProductNotFoundException(String retailerId) {
    super("catalog product not found: " + retailerId);
  }
}
