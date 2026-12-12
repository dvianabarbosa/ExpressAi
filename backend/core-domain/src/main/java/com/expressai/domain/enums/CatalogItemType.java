package com.expressai.domain.enums;

/**
 * Type of file an item inside a CATALOG-type bot asset stores. Currently only images are
 * supported; extending to documents/videos is a matter of adding new constants and adjusting
 * the upload service's content-type whitelist.
 */
public enum CatalogItemType {
  IMAGE
}
