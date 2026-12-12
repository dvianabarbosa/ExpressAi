package com.expressai.persistence.asset;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaCatalogMetadataRepository extends JpaRepository<CatalogMetadataJpaEntity, String> {

  List<CatalogMetadataJpaEntity> findByBotAssetIdIn(Collection<String> botAssetIds);
}
