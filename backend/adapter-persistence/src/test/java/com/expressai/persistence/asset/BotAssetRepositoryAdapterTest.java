package com.expressai.persistence.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.enums.BotAssetType;
import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.MetaCatalogId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.CatalogAssetData;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Guards the orphan-tolerance hardening: a CATALOG (or any) parent row whose side row is missing
 * must degrade to "absent" rather than throwing, so a single bad asset can't crash the whole
 * WhatsApp ingest before the AI reply. Regression test for the Mi'u orphaned-catalog incident.
 */
class BotAssetRepositoryAdapterTest {

  private final JpaBotAssetRepository parents = mock(JpaBotAssetRepository.class);
  private final JpaCatalogMetadataRepository catalogMeta = mock(JpaCatalogMetadataRepository.class);
  private final JpaDocumentMetadataRepository documentMeta =
      mock(JpaDocumentMetadataRepository.class);

  private final BotAssetRepositoryAdapter adapter =
      new BotAssetRepositoryAdapter(parents, catalogMeta, documentMeta);

  @Test
  void findCatalogByBotId_returnsEmpty_whenCatalogSideRowIsMissing() {
    BotAssetJpaEntity orphan = catalogParent("asset-1", "bot-1");
    when(parents.findFirstByBotIdAndAssetType("bot-1", BotAssetType.CATALOG))
        .thenReturn(Optional.of(orphan));
    when(catalogMeta.findById("asset-1")).thenReturn(Optional.empty()); // side row missing

    // Previously threw IllegalStateException ("missing its side-table row"), which crashed ingest.
    assertThat(adapter.findCatalogByBotId(BotId.of("bot-1"))).isEmpty();
  }

  @Test
  void findCatalogByBotId_returnsAsset_whenSideRowPresent() {
    BotAssetJpaEntity parent = catalogParent("asset-1", "bot-1");
    when(parents.findFirstByBotIdAndAssetType("bot-1", BotAssetType.CATALOG))
        .thenReturn(Optional.of(parent));
    when(catalogMeta.findById("asset-1")).thenReturn(Optional.of(catalogSide("asset-1")));

    Optional<BotAsset> result = adapter.findCatalogByBotId(BotId.of("bot-1"));

    assertThat(result).isPresent();
    assertThat(result.get().catalogData().map(d -> d.metaCatalogId().value())).contains("cat-123");
  }

  @Test
  void findAllByBotId_skipsOrphanRows_andKeepsHealthyOnes() {
    BotAssetJpaEntity healthy = catalogParent("good", "bot-1");
    BotAssetJpaEntity orphan = catalogParent("orphan", "bot-1");
    when(parents.findByBotIdOrderByCreatedAtDesc("bot-1")).thenReturn(List.of(healthy, orphan));
    // Batch side-load returns only the healthy asset's side row.
    when(catalogMeta.findByBotAssetIdIn(anyCollection())).thenReturn(List.of(catalogSide("good")));

    List<BotAsset> result = adapter.findAllByBotId(BotId.of("bot-1"));

    assertThat(result).extracting(a -> a.id().value()).containsExactly("good");
  }

  /**
   * Guards the V107 mapping: {@code origin} and {@code waba_connected_at} must survive the
   * domain → JPA-entity → domain trip through {@link BotAssetRepositoryAdapter#save} and
   * {@link BotAssetRepositoryAdapter#findById}. {@code parents}/{@code catalogMeta} are plain
   * mocks in this class (no real database), so the "round trip" is wired by hand: capture what
   * {@code save} writes to each side and hand it back on the following {@code findById} reads —
   * that still exercises the real {@code saveSide}/{@code toCatalogData} conversion code, just
   * without a Postgres instance backing it.
   */
  @Test
  void catalogSideRowRoundTripsOriginAndWabaConnectedAt() {
    Instant at = Instant.parse("2026-09-03T10:00:00Z");
    BotId botId = BotId.of("bot-1");
    UserId ownerId = UserId.of("owner-1");
    BotAsset asset =
        BotAsset.createCatalog(
            BotAssetId.of("ba_rt"),
            botId,
            ownerId,
            "Menu",
            new CatalogAssetData(MetaCatalogId.of("cat_rt"), "biz_rt", CatalogOrigin.ATTACHED, at),
            at);

    when(parents.findById("ba_rt")).thenReturn(Optional.empty());
    when(catalogMeta.findById("ba_rt")).thenReturn(Optional.empty());

    adapter.save(asset);

    ArgumentCaptor<BotAssetJpaEntity> parentCaptor = ArgumentCaptor.forClass(BotAssetJpaEntity.class);
    ArgumentCaptor<CatalogMetadataJpaEntity> sideCaptor =
        ArgumentCaptor.forClass(CatalogMetadataJpaEntity.class);
    verify(parents).save(parentCaptor.capture());
    verify(catalogMeta).save(sideCaptor.capture());

    when(parents.findById("ba_rt")).thenReturn(Optional.of(parentCaptor.getValue()));
    when(catalogMeta.findById("ba_rt")).thenReturn(Optional.of(sideCaptor.getValue()));

    CatalogAssetData data =
        adapter.findById(BotAssetId.of("ba_rt")).orElseThrow().catalogData().orElseThrow();
    assertThat(data.origin()).isEqualTo(CatalogOrigin.ATTACHED);
    assertThat(data.wabaConnectedAt()).isEqualTo(at);
  }

  private static BotAssetJpaEntity catalogParent(String id, String botId) {
    BotAssetJpaEntity e = new BotAssetJpaEntity(id, botId, "owner-1", BotAssetType.CATALOG);
    e.setName("catalog");
    e.setCreatedAt(Instant.parse("2026-05-04T07:52:45Z"));
    e.setUpdatedAt(Instant.parse("2026-05-04T07:52:45Z"));
    return e;
  }

  private static CatalogMetadataJpaEntity catalogSide(String botAssetId) {
    CatalogMetadataJpaEntity s = new CatalogMetadataJpaEntity(botAssetId);
    s.setMetaCatalogId("cat-123");
    s.setBusinessId("biz-1");
    s.setOrigin("CREATED");
    return s;
  }
}
