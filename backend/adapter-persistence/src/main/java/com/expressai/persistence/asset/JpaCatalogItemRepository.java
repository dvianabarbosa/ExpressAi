package com.expressai.persistence.asset;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaCatalogItemRepository extends JpaRepository<CatalogItemJpaEntity, String> {

  List<CatalogItemJpaEntity> findByBotAssetIdOrderByCreatedAtDesc(String botAssetId);
}
