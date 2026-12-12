package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.UploadCatalogItemUseCase;
import com.expressai.application.port.in.UploadCatalogItemUseCase.Command;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.CatalogItemRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObject;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObjectRequest;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.entity.CatalogItem;
import com.expressai.domain.enums.CatalogItemType;
import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.exception.AssetOwnershipException;
import com.expressai.domain.exception.BotAssetNotFoundException;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.MetaCatalogId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.CatalogAssetData;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UploadCatalogItemServiceTest {

  private static final Instant NOW = Instant.parse("2026-05-12T10:00:00Z");
  private static final UserId OWNER = UserId.of("u_1");
  private static final UserId STRANGER = UserId.of("u_2");
  private static final BotAssetId CATALOG_ASSET = BotAssetId.of("ba_1");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final byte[] BYTES = new byte[] {1, 2, 3, 4};

  @Mock private BotAssetRepository assets;
  @Mock private CatalogItemRepository items;
  @Mock private ObjectStorageGateway storage;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private UploadCatalogItemUseCase service;

  @BeforeEach
  void setUp() {
    service = new UploadCatalogItemService(assets, items, storage, ids, clock);
  }

  private BotAsset ownedCatalogAsset() {
    return BotAsset.createCatalog(
        CATALOG_ASSET,
        BOT_ID,
        OWNER,
        "Catalog",
        new CatalogAssetData(MetaCatalogId.of("m1"), "biz", CatalogOrigin.CREATED, null),
        NOW);
  }

  @Test
  void uploadsBytesAndPersistsItemWithReturnedUrl() {
    when(assets.findById(CATALOG_ASSET)).thenReturn(Optional.of(ownedCatalogAsset()));
    when(ids.newId()).thenReturn("ci_1");
    when(clock.now()).thenReturn(NOW);
    when(storage.upload(any(StoredObjectRequest.class)))
        .thenReturn(
            new StoredObject(
                "dailymenu/u_1/ci_1.png",
                "https://b.s3.eu-west-1.amazonaws.com/dailymenu/u_1/ci_1.png"));
    when(items.save(any(CatalogItem.class))).thenAnswer(inv -> inv.getArgument(0));

    CatalogItem created =
        service.upload(new Command(OWNER, CATALOG_ASSET, BYTES, "image/png", "menu.png"));

    assertThat(created.id().value()).isEqualTo("ci_1");
    assertThat(created.botAssetId()).isEqualTo(CATALOG_ASSET);
    assertThat(created.ownerId()).isEqualTo(OWNER);
    assertThat(created.type()).isEqualTo(CatalogItemType.IMAGE);
    assertThat(created.storageKey()).isEqualTo("dailymenu/u_1/ci_1.png");
    assertThat(created.publicUrl())
        .isEqualTo("https://b.s3.eu-west-1.amazonaws.com/dailymenu/u_1/ci_1.png");
    assertThat(created.contentType()).isEqualTo("image/png");
    assertThat(created.sizeBytes()).isEqualTo(BYTES.length);
    assertThat(created.originalFilename()).isEqualTo("menu.png");
    assertThat(created.createdAt()).isEqualTo(NOW);

    ArgumentCaptor<StoredObjectRequest> req = ArgumentCaptor.forClass(StoredObjectRequest.class);
    verify(storage).upload(req.capture());
    assertThat(req.getValue().contentType()).isEqualTo("image/png");
    assertThat(req.getValue().keySuffix()).isEqualTo("u_1/ci_1.png");
    assertThat(req.getValue().bytes()).isEqualTo(BYTES);
  }

  @Test
  void normalizesUppercaseContentType() {
    when(assets.findById(CATALOG_ASSET)).thenReturn(Optional.of(ownedCatalogAsset()));
    when(ids.newId()).thenReturn("ci_2");
    when(clock.now()).thenReturn(NOW);
    when(storage.upload(any()))
        .thenReturn(new StoredObject("dailymenu/u_1/ci_2.jpg", "https://u/ci_2.jpg"));
    when(items.save(any(CatalogItem.class))).thenAnswer(inv -> inv.getArgument(0));

    CatalogItem created =
        service.upload(new Command(OWNER, CATALOG_ASSET, BYTES, "IMAGE/JPEG", "x.jpg"));

    assertThat(created.contentType()).isEqualTo("image/jpeg");
  }

  @Test
  void rejectsUnsupportedContentType() {
    assertThatThrownBy(
            () ->
                service.upload(
                    new Command(OWNER, CATALOG_ASSET, BYTES, "image/svg+xml", "x")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unsupported image content type");

    verifyNoInteractions(storage, items);
  }

  @Test
  void throwsAssetNotFoundWhenMissing() {
    when(assets.findById(CATALOG_ASSET)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.upload(
                    new Command(OWNER, CATALOG_ASSET, BYTES, "image/png", "x.png")))
        .isInstanceOf(BotAssetNotFoundException.class);

    verifyNoInteractions(storage);
    verify(items, never()).save(any());
  }

  @Test
  void throwsOwnershipExceptionForStranger() {
    when(assets.findById(CATALOG_ASSET)).thenReturn(Optional.of(ownedCatalogAsset()));

    assertThatThrownBy(
            () ->
                service.upload(
                    new Command(STRANGER, CATALOG_ASSET, BYTES, "image/png", "x.png")))
        .isInstanceOf(AssetOwnershipException.class);

    verifyNoInteractions(storage);
    verify(items, never()).save(any());
  }

  @Test
  void doesNotPersistWhenStorageUploadFails() {
    when(assets.findById(CATALOG_ASSET)).thenReturn(Optional.of(ownedCatalogAsset()));
    when(ids.newId()).thenReturn("ci_3");
    when(storage.upload(any())).thenThrow(new RuntimeException("S3 said no"));

    assertThatThrownBy(
            () ->
                service.upload(
                    new Command(OWNER, CATALOG_ASSET, BYTES, "image/png", "x.png")))
        .isInstanceOf(RuntimeException.class)
        .hasMessageContaining("S3 said no");

    verify(items, never()).save(any());
  }

  @Test
  void rejectsEmptyBytesAtCommandLevel() {
    assertThatThrownBy(
            () -> new Command(OWNER, CATALOG_ASSET, new byte[0], "image/png", "x.png"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
