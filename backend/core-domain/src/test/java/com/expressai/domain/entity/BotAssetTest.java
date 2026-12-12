package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.enums.BotAssetType;
import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.exception.AssetOwnershipException;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.MetaCatalogId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.CatalogAssetData;
import com.expressai.domain.valuetype.DocumentAssetData;
import java.time.Instant;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class BotAssetTest {

  private static final BotAssetId ASSET_ID = BotAssetId.of("ba_1");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final UserId STRANGER = UserId.of("u_2");
  private static final Instant NOW = Instant.parse("2026-05-12T10:00:00Z");

  private CatalogAssetData newCatalogData() {
    return new CatalogAssetData(MetaCatalogId.of("mc_123"), "biz_1", CatalogOrigin.CREATED, null);
  }

  private DocumentAssetData newDocumentData() {
    return new DocumentAssetData(
        "bots/u_1/menu.pdf",
        "https://bucket.s3.eu-west-1.amazonaws.com/bots/u_1/menu.pdf",
        "application/pdf",
        2048L,
        "menu.pdf",
        "menu text");
  }

  @Nested
  class CreationCatalog {

    @Test
    void exposesAllFields() {
      BotAsset asset =
          BotAsset.createCatalog(ASSET_ID, BOT_ID, OWNER, "My Catalog", newCatalogData(), NOW);

      assertThat(asset.id()).isEqualTo(ASSET_ID);
      assertThat(asset.botId()).isEqualTo(BOT_ID);
      assertThat(asset.ownerId()).isEqualTo(OWNER);
      assertThat(asset.name()).isEqualTo("My Catalog");
      assertThat(asset.type()).isEqualTo(BotAssetType.CATALOG);
      assertThat(asset.catalogData()).isPresent();
      assertThat(asset.documentData()).isEmpty();
      assertThat(asset.createdAt()).isEqualTo(NOW);
      assertThat(asset.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void rejectsBlankName() {
      assertThatThrownBy(
              () -> BotAsset.createCatalog(ASSET_ID, BOT_ID, OWNER, " ", newCatalogData(), NOW))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("name");
    }
  }

  @Nested
  class CreationDocument {

    @Test
    void exposesAllFields() {
      BotAsset asset =
          BotAsset.createDocument(ASSET_ID, BOT_ID, OWNER, "menu.pdf", newDocumentData(), NOW);

      assertThat(asset.type()).isEqualTo(BotAssetType.DOCUMENT);
      assertThat(asset.documentData()).isPresent();
      assertThat(asset.documentData().orElseThrow().sizeBytes()).isEqualTo(2048L);
      assertThat(asset.catalogData()).isEmpty();
    }
  }

  @Nested
  class Ownership {

    @Test
    void allowsOwner() {
      BotAsset asset =
          BotAsset.createCatalog(ASSET_ID, BOT_ID, OWNER, "n", newCatalogData(), NOW);
      assertThatCode(() -> asset.assertOwnedBy(OWNER)).doesNotThrowAnyException();
    }

    @Test
    void rejectsStranger() {
      BotAsset asset =
          BotAsset.createDocument(ASSET_ID, BOT_ID, OWNER, "n", newDocumentData(), NOW);
      assertThatThrownBy(() -> asset.assertOwnedBy(STRANGER))
          .isInstanceOf(AssetOwnershipException.class);
    }
  }

  @Nested
  class DocumentMutations {

    @Test
    void replaceDocumentExtractedTextUpdatesPayloadAndTimestamp() {
      BotAsset asset =
          BotAsset.createDocument(ASSET_ID, BOT_ID, OWNER, "menu.pdf", newDocumentData(), NOW);
      asset.replaceDocumentExtractedText("backfilled body", NOW.plusSeconds(30));

      assertThat(asset.documentData().orElseThrow().extractedText())
          .isEqualTo("backfilled body");
      assertThat(asset.documentData().orElseThrow().storageKey())
          .isEqualTo("bots/u_1/menu.pdf");
      assertThat(asset.updatedAt()).isEqualTo(NOW.plusSeconds(30));
    }

    @Test
    void replaceDocumentExtractedTextOnCatalogAssetFails() {
      BotAsset asset =
          BotAsset.createCatalog(ASSET_ID, BOT_ID, OWNER, "n", newCatalogData(), NOW);

      assertThatThrownBy(() -> asset.replaceDocumentExtractedText("x", NOW))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("DOCUMENT");
    }
  }

  @Nested
  class Renaming {

    @Test
    void renameUpdatesNameAndTimestamp() {
      BotAsset asset =
          BotAsset.createDocument(ASSET_ID, BOT_ID, OWNER, "old.pdf", newDocumentData(), NOW);
      asset.rename("new.pdf", NOW.plusSeconds(1));

      assertThat(asset.name()).isEqualTo("new.pdf");
      assertThat(asset.updatedAt()).isEqualTo(NOW.plusSeconds(1));
    }

    @Test
    void renameRejectsBlank() {
      BotAsset asset =
          BotAsset.createDocument(ASSET_ID, BOT_ID, OWNER, "old.pdf", newDocumentData(), NOW);
      assertThatThrownBy(() -> asset.rename(" ", NOW)).isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Nested
  class Rehydration {

    @Test
    void rehydratePreservesAllFields() {
      BotAsset asset =
          BotAsset.rehydrate(
              ASSET_ID, BOT_ID, OWNER, "n", newCatalogData(), NOW, NOW.plusSeconds(60));

      assertThat(asset.id()).isEqualTo(ASSET_ID);
      assertThat(asset.botId()).isEqualTo(BOT_ID);
      assertThat(asset.createdAt()).isEqualTo(NOW);
      assertThat(asset.updatedAt()).isEqualTo(NOW.plusSeconds(60));
    }
  }
}
