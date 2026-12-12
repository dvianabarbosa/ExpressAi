package com.expressai.domain.id;

/**
 * Identity of a single item (today: image) inside a CATALOG-type bot asset. Items live in the
 * {@code catalog_items} table and reference their parent via {@link BotAssetId}.
 */
public record CatalogItemId(String value) {

  public CatalogItemId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("catalog item id must not be blank");
    }
  }

  public static CatalogItemId of(String value) {
    return new CatalogItemId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
