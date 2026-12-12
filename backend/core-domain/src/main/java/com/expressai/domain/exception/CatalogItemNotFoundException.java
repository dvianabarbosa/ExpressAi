package com.expressai.domain.exception;

import com.expressai.domain.id.CatalogItemId;

/** Raised when a {@link com.expressai.domain.entity.CatalogItem} lookup misses. */
public final class CatalogItemNotFoundException extends RuntimeException {

  public CatalogItemNotFoundException(CatalogItemId id) {
    super("catalog item not found: " + id);
  }
}
