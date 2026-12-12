package com.expressai.domain.enums;

/**
 * Discriminator for the {@code bot_assets} parent row. Each value corresponds to exactly one
 * side table holding type-specific fields:
 *
 * <ul>
 *   <li>{@link #CATALOG} — Meta product catalog reference; side table {@code catalog_metadata}
 *   <li>{@link #DOCUMENT} — knowledge-base file in object storage; side table
 *       {@code document_metadata}
 * </ul>
 *
 * <p>Adding a new variant (e.g. {@code REPORT}) requires a new side table, a new value-type
 * payload, and an update to the {@code bot_assets_asset_type_chk} check constraint.
 */
public enum BotAssetType {
  CATALOG,
  DOCUMENT
}
