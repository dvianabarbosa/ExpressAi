package com.expressai.persistence.asset;

import com.expressai.application.port.out.CatalogItemRepository;
import com.expressai.domain.entity.CatalogItem;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.CatalogItemId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class CatalogItemRepositoryAdapter implements CatalogItemRepository {

  private final JpaCatalogItemRepository jpa;

  public CatalogItemRepositoryAdapter(JpaCatalogItemRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Optional<CatalogItem> findById(CatalogItemId id) {
    return jpa.findById(id.value()).map(CatalogItemRepositoryAdapter::toDomain);
  }

  @Override
  public List<CatalogItem> findByBotAssetId(BotAssetId botAssetId) {
    return jpa.findByBotAssetIdOrderByCreatedAtDesc(botAssetId.value()).stream()
        .map(CatalogItemRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public CatalogItem save(CatalogItem item) {
    CatalogItemJpaEntity row =
        jpa.findById(item.id().value())
            .orElseGet(
                () ->
                    new CatalogItemJpaEntity(
                        item.id().value(),
                        item.botAssetId().value(),
                        item.ownerId().value()));
    row.setType(item.type());
    row.setStorageKey(item.storageKey());
    row.setPublicUrl(item.publicUrl());
    row.setContentType(item.contentType());
    row.setSizeBytes(item.sizeBytes());
    row.setOriginalFilename(item.originalFilename());
    row.setCreatedAt(item.createdAt());
    jpa.save(row);
    return item;
  }

  @Override
  public void delete(CatalogItemId id) {
    jpa.deleteById(id.value());
  }

  static CatalogItem toDomain(CatalogItemJpaEntity row) {
    return CatalogItem.rehydrate(
        CatalogItemId.of(row.getId()),
        BotAssetId.of(row.getBotAssetId()),
        UserId.of(row.getUserId()),
        row.getType(),
        row.getStorageKey(),
        row.getPublicUrl(),
        row.getContentType(),
        row.getSizeBytes(),
        row.getOriginalFilename(),
        row.getCreatedAt());
  }
}
