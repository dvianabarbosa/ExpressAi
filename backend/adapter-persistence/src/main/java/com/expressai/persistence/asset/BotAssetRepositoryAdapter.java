package com.expressai.persistence.asset;

import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.enums.BotAssetType;
import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.MetaCatalogId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BotAssetData;
import com.expressai.domain.valuetype.CatalogAssetData;
import com.expressai.domain.valuetype.DocumentAssetData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Maps between the {@link BotAsset} domain aggregate and the joined-inheritance row shape
 * ({@link BotAssetJpaEntity} parent + {@link CatalogMetadataJpaEntity} /
 * {@link DocumentMetadataJpaEntity} side rows). List queries batch-load side rows by id IN (...)
 * to keep the join cost at one extra SELECT per result set.
 */
@Repository
public class BotAssetRepositoryAdapter implements BotAssetRepository {

  private static final Logger log = LoggerFactory.getLogger(BotAssetRepositoryAdapter.class);

  private final JpaBotAssetRepository parents;
  private final JpaCatalogMetadataRepository catalogMeta;
  private final JpaDocumentMetadataRepository documentMeta;

  public BotAssetRepositoryAdapter(
      JpaBotAssetRepository parents,
      JpaCatalogMetadataRepository catalogMeta,
      JpaDocumentMetadataRepository documentMeta) {
    this.parents = parents;
    this.catalogMeta = catalogMeta;
    this.documentMeta = documentMeta;
  }

  @Override
  public Optional<BotAsset> findById(BotAssetId id) {
    return parents.findById(id.value()).flatMap(this::loadOne);
  }

  @Override
  public Optional<BotAsset> findCatalogByBotId(BotId botId) {
    return parents
        .findFirstByBotIdAndAssetType(botId.value(), BotAssetType.CATALOG)
        .flatMap(this::loadOne);
  }

  @Override
  public List<BotAsset> findDocumentsByBotId(BotId botId) {
    List<BotAssetJpaEntity> rows =
        parents.findByBotIdAndAssetTypeOrderByCreatedAtAsc(botId.value(), BotAssetType.DOCUMENT);
    return loadAll(rows);
  }

  @Override
  public List<BotAsset> findAllByBotId(BotId botId) {
    return loadAll(parents.findByBotIdOrderByCreatedAtDesc(botId.value()));
  }

  @Override
  public List<BotAsset> findPdfDocumentsWithoutExtractedText() {
    List<DocumentMetadataJpaEntity> sides =
        documentMeta.findByContentTypeAndExtractedText("application/pdf", "");
    if (sides.isEmpty()) {
      return List.of();
    }
    Map<String, DocumentMetadataJpaEntity> sideById = new HashMap<>();
    for (DocumentMetadataJpaEntity s : sides) {
      sideById.put(s.getBotAssetId(), s);
    }
    List<BotAssetJpaEntity> rows = parents.findAllById(sideById.keySet());
    List<BotAsset> out = new ArrayList<>(rows.size());
    for (BotAssetJpaEntity row : rows) {
      DocumentMetadataJpaEntity side = sideById.get(row.getId());
      out.add(toDomain(row, toDocumentData(side)));
    }
    return out;
  }

  @Override
  @Transactional
  public BotAsset save(BotAsset asset) {
    BotAssetJpaEntity row =
        parents
            .findById(asset.id().value())
            .orElseGet(
                () ->
                    new BotAssetJpaEntity(
                        asset.id().value(),
                        asset.botId().value(),
                        asset.ownerId().value(),
                        asset.type()));
    row.setName(asset.name());
    row.setCreatedAt(asset.createdAt());
    row.setUpdatedAt(asset.updatedAt());
    parents.save(row);
    saveSide(asset);
    return asset;
  }

  @Override
  public void delete(BotAssetId id) {
    // DB-level CASCADE on side tables removes catalog_metadata / document_metadata atomically.
    parents.deleteById(id.value());
  }

  // ── Side-row loading ──────────────────────────────────────────────────────

  /** Loads a single asset, or empty when its side row is missing (an orphaned parent). Degrading
   *  to "absent" here keeps a data glitch on one asset from failing the caller's whole request —
   *  e.g. a missing CATALOG side row must not crash WhatsApp ingest before the AI reply. */
  private Optional<BotAsset> loadOne(BotAssetJpaEntity row) {
    BotAssetData side = loadSideOrNull(row);
    if (side == null) {
      logMissingSide(row.getId());
      return Optional.empty();
    }
    return Optional.of(toDomain(row, side));
  }

  private List<BotAsset> loadAll(List<BotAssetJpaEntity> rows) {
    if (rows.isEmpty()) {
      return List.of();
    }
    List<String> catalogIds = new ArrayList<>();
    List<String> documentIds = new ArrayList<>();
    for (BotAssetJpaEntity row : rows) {
      switch (row.getAssetType()) {
        case CATALOG -> catalogIds.add(row.getId());
        case DOCUMENT -> documentIds.add(row.getId());
      }
    }
    Map<String, CatalogMetadataJpaEntity> catalogSides = new HashMap<>();
    if (!catalogIds.isEmpty()) {
      for (CatalogMetadataJpaEntity s : catalogMeta.findByBotAssetIdIn(catalogIds)) {
        catalogSides.put(s.getBotAssetId(), s);
      }
    }
    Map<String, DocumentMetadataJpaEntity> documentSides = new HashMap<>();
    if (!documentIds.isEmpty()) {
      for (DocumentMetadataJpaEntity s : documentMeta.findByBotAssetIdIn(documentIds)) {
        documentSides.put(s.getBotAssetId(), s);
      }
    }
    List<BotAsset> out = new ArrayList<>(rows.size());
    for (BotAssetJpaEntity row : rows) {
      BotAssetData payload =
          switch (row.getAssetType()) {
            case CATALOG -> {
              CatalogMetadataJpaEntity s = catalogSides.get(row.getId());
              yield s == null ? null : toCatalogData(s);
            }
            case DOCUMENT -> {
              DocumentMetadataJpaEntity s = documentSides.get(row.getId());
              yield s == null ? null : toDocumentData(s);
            }
          };
      if (payload == null) {
        logMissingSide(row.getId());
        continue;
      }
      out.add(toDomain(row, payload));
    }
    return out;
  }

  /** Returns the type-specific side data for {@code row}, or {@code null} when the side row is
   *  absent (an orphaned parent — e.g. left behind by a non-atomic save before {@link #save} was
   *  made transactional). */
  private BotAssetData loadSideOrNull(BotAssetJpaEntity row) {
    return switch (row.getAssetType()) {
      case CATALOG ->
          catalogMeta.findById(row.getId()).map(BotAssetRepositoryAdapter::toCatalogData).orElse(null);
      case DOCUMENT ->
          documentMeta.findById(row.getId()).map(BotAssetRepositoryAdapter::toDocumentData).orElse(null);
    };
  }

  private static void logMissingSide(String id) {
    log.warn(
        "bot_asset {} is missing its side-table row — treating the asset as absent. This is a "
            + "DB-integrity issue (orphaned parent, likely a partial save); the asset should be "
            + "recreated or deleted.",
        id);
  }

  // ── Side-row writing ──────────────────────────────────────────────────────

  private void saveSide(BotAsset asset) {
    switch (asset.payload()) {
      case CatalogAssetData c -> {
        CatalogMetadataJpaEntity side =
            catalogMeta
                .findById(asset.id().value())
                .orElseGet(() -> new CatalogMetadataJpaEntity(asset.id().value()));
        side.setMetaCatalogId(c.metaCatalogId().value());
        side.setBusinessId(c.businessId());
        side.setOrigin(c.origin().name());
        side.setWabaConnectedAt(c.wabaConnectedAt());
        catalogMeta.save(side);
      }
      case DocumentAssetData d -> {
        DocumentMetadataJpaEntity side =
            documentMeta
                .findById(asset.id().value())
                .orElseGet(() -> new DocumentMetadataJpaEntity(asset.id().value()));
        side.setStorageKey(d.storageKey());
        side.setPublicUrl(d.publicUrl());
        side.setContentType(d.contentType());
        side.setSizeBytes(d.sizeBytes());
        side.setOriginalFilename(d.originalFilename());
        side.setExtractedText(d.extractedText());
        documentMeta.save(side);
      }
    }
  }

  // ── Domain conversion ─────────────────────────────────────────────────────

  private static BotAsset toDomain(BotAssetJpaEntity row, BotAssetData payload) {
    return BotAsset.rehydrate(
        BotAssetId.of(row.getId()),
        BotId.of(row.getBotId()),
        UserId.of(row.getUserId()),
        row.getName(),
        payload,
        row.getCreatedAt(),
        row.getUpdatedAt());
  }

  private static CatalogAssetData toCatalogData(CatalogMetadataJpaEntity side) {
    return new CatalogAssetData(
        MetaCatalogId.of(side.getMetaCatalogId()),
        side.getBusinessId(),
        CatalogOrigin.valueOf(side.getOrigin()),
        side.getWabaConnectedAt());
  }

  private static DocumentAssetData toDocumentData(DocumentMetadataJpaEntity side) {
    return new DocumentAssetData(
        side.getStorageKey(),
        side.getPublicUrl(),
        side.getContentType(),
        side.getSizeBytes(),
        side.getOriginalFilename(),
        side.getExtractedText());
  }
}
