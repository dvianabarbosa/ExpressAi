package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.enums.CatalogItemType;
import com.expressai.domain.exception.AssetOwnershipException;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.CatalogItemId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class CatalogItemTest {

  private static final CatalogItemId ITEM_ID = CatalogItemId.of("ci_1");
  private static final BotAssetId BOT_ASSET_ID = BotAssetId.of("ba_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final UserId STRANGER = UserId.of("u_2");
  private static final Instant NOW = Instant.parse("2026-05-12T10:00:00Z");

  private CatalogItem newItem() {
    return CatalogItem.create(
        ITEM_ID,
        BOT_ASSET_ID,
        OWNER,
        CatalogItemType.IMAGE,
        "dailymenu/u_1/abc.png",
        "https://bucket.s3.eu-west-1.amazonaws.com/dailymenu/u_1/abc.png",
        "image/png",
        1024L,
        "menu.png",
        NOW);
  }

  @Nested
  class Creation {

    @Test
    void exposesAllFields() {
      CatalogItem item = newItem();

      assertThat(item.id()).isEqualTo(ITEM_ID);
      assertThat(item.botAssetId()).isEqualTo(BOT_ASSET_ID);
      assertThat(item.ownerId()).isEqualTo(OWNER);
      assertThat(item.type()).isEqualTo(CatalogItemType.IMAGE);
      assertThat(item.storageKey()).isEqualTo("dailymenu/u_1/abc.png");
      assertThat(item.publicUrl())
          .isEqualTo("https://bucket.s3.eu-west-1.amazonaws.com/dailymenu/u_1/abc.png");
      assertThat(item.contentType()).isEqualTo("image/png");
      assertThat(item.sizeBytes()).isEqualTo(1024L);
      assertThat(item.originalFilename()).isEqualTo("menu.png");
      assertThat(item.createdAt()).isEqualTo(NOW);
    }

    @Test
    void rejectsBlankStorageKey() {
      assertThatThrownBy(
              () ->
                  CatalogItem.create(
                      ITEM_ID, BOT_ASSET_ID, OWNER, CatalogItemType.IMAGE,
                      " ", "https://u", "image/png", 1L, "x.png", NOW))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("storageKey");
    }

    @Test
    void rejectsBlankPublicUrl() {
      assertThatThrownBy(
              () ->
                  CatalogItem.create(
                      ITEM_ID, BOT_ASSET_ID, OWNER, CatalogItemType.IMAGE,
                      "k", " ", "image/png", 1L, "x.png", NOW))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("publicUrl");
    }

    @Test
    void rejectsBlankContentType() {
      assertThatThrownBy(
              () ->
                  CatalogItem.create(
                      ITEM_ID, BOT_ASSET_ID, OWNER, CatalogItemType.IMAGE,
                      "k", "https://u", " ", 1L, "x.png", NOW))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("contentType");
    }

    @Test
    void rejectsBlankFilename() {
      assertThatThrownBy(
              () ->
                  CatalogItem.create(
                      ITEM_ID, BOT_ASSET_ID, OWNER, CatalogItemType.IMAGE,
                      "k", "https://u", "image/png", 1L, " ", NOW))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("originalFilename");
    }

    @Test
    void rejectsNegativeSize() {
      assertThatThrownBy(
              () ->
                  CatalogItem.create(
                      ITEM_ID, BOT_ASSET_ID, OWNER, CatalogItemType.IMAGE,
                      "k", "https://u", "image/png", -1L, "x.png", NOW))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("sizeBytes");
    }
  }

  @Nested
  class Ownership {

    @Test
    void allowsOwner() {
      assertThatCode(() -> newItem().assertOwnedBy(OWNER)).doesNotThrowAnyException();
    }

    @Test
    void rejectsStranger() {
      assertThatThrownBy(() -> newItem().assertOwnedBy(STRANGER))
          .isInstanceOf(AssetOwnershipException.class);
    }
  }

  @Nested
  class Rehydration {

    @Test
    void rehydratePreservesAllFields() {
      CatalogItem item =
          CatalogItem.rehydrate(
              ITEM_ID, BOT_ASSET_ID, OWNER, CatalogItemType.IMAGE,
              "k/y.png", "https://u/y.png", "image/jpeg", 2048L, "y.jpg", NOW);

      assertThat(item.storageKey()).isEqualTo("k/y.png");
      assertThat(item.publicUrl()).isEqualTo("https://u/y.png");
      assertThat(item.contentType()).isEqualTo("image/jpeg");
      assertThat(item.sizeBytes()).isEqualTo(2048L);
      assertThat(item.createdAt()).isEqualTo(NOW);
    }
  }
}
