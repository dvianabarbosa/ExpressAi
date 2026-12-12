package com.expressai.domain.id;

/**
 * The catalog id assigned by Meta's Graph API (numeric, opaque). Distinct from {@link CatalogId},
 * which is our internal handle — a single Meta catalog could in principle be re-imported under a
 * new {@code CatalogId} without losing the upstream binding.
 */
public record MetaCatalogId(String value) {

  public MetaCatalogId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("meta catalog id must not be blank");
    }
  }

  public static MetaCatalogId of(String value) {
    return new MetaCatalogId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
