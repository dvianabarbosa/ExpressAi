package com.expressai.domain.valuetype;

/**
 * Type-specific payload of a {@link com.expressai.domain.entity.BotAsset}. Sealed so callers can
 * exhaustively switch on the variant and so adding a future asset type (e.g. report) is a
 * compile-time fan-out rather than a silent gap.
 */
public sealed interface BotAssetData
    permits CatalogAssetData, DocumentAssetData {}
