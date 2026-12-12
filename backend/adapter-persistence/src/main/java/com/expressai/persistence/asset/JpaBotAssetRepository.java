package com.expressai.persistence.asset;

import com.expressai.domain.enums.BotAssetType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaBotAssetRepository extends JpaRepository<BotAssetJpaEntity, String> {

  Optional<BotAssetJpaEntity> findFirstByBotIdAndAssetType(String botId, BotAssetType assetType);

  List<BotAssetJpaEntity> findByBotIdAndAssetTypeOrderByCreatedAtAsc(
      String botId, BotAssetType assetType);

  List<BotAssetJpaEntity> findByBotIdOrderByCreatedAtDesc(String botId);

  List<BotAssetJpaEntity> findByUserIdAndAssetTypeOrderByCreatedAtDesc(
      String userId, BotAssetType assetType);
}
