package com.expressai.application.service;

import com.expressai.application.port.in.UploadCatalogItemUseCase;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.CatalogItemRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObject;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObjectRequest;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.entity.CatalogItem;
import com.expressai.domain.enums.BotAssetType;
import com.expressai.domain.enums.CatalogItemType;
import com.expressai.domain.exception.BotAssetNotFoundException;
import com.expressai.domain.id.CatalogItemId;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Uploads a single image to object storage and records it as a {@link CatalogItem} under a
 * CATALOG-type bot asset. Ownership is enforced by loading the parent asset and asking it —
 * domain stays the source of truth.
 *
 * <p>Content-type validation: only the four formats Meta accepts as catalog imagery
 * (PNG/JPEG/WEBP/GIF) are allowed.
 */
@Service
public final class UploadCatalogItemService implements UploadCatalogItemUseCase {

  private static final Set<String> ALLOWED_IMAGE_TYPES =
      Set.of("image/png", "image/jpeg", "image/webp", "image/gif");

  private final BotAssetRepository assets;
  private final CatalogItemRepository items;
  private final ObjectStorageGateway storage;
  private final IdGenerator ids;
  private final Clock clock;

  public UploadCatalogItemService(
      BotAssetRepository assets,
      CatalogItemRepository items,
      ObjectStorageGateway storage,
      IdGenerator ids,
      Clock clock) {
    this.assets = Objects.requireNonNull(assets, "assets");
    this.items = Objects.requireNonNull(items, "items");
    this.storage = Objects.requireNonNull(storage, "storage");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public CatalogItem upload(Command command) {
    String normalizedContentType = command.contentType().toLowerCase(Locale.ROOT);
    if (!ALLOWED_IMAGE_TYPES.contains(normalizedContentType)) {
      throw new IllegalArgumentException(
          "Unsupported image content type: " + command.contentType());
    }

    BotAsset parent =
        assets
            .findById(command.catalogAssetId())
            .orElseThrow(() -> new BotAssetNotFoundException(command.catalogAssetId()));
    parent.assertOwnedBy(command.requestingUser());
    if (parent.type() != BotAssetType.CATALOG) {
      throw new BotAssetNotFoundException(command.catalogAssetId());
    }

    String itemId = ids.newId();
    String keySuffix =
        command.requestingUser().value() + "/" + itemId + extensionFor(normalizedContentType);
    StoredObject stored =
        storage.upload(
            new StoredObjectRequest(command.bytes(), normalizedContentType, keySuffix));

    CatalogItem item =
        CatalogItem.create(
            CatalogItemId.of(itemId),
            parent.id(),
            parent.ownerId(),
            CatalogItemType.IMAGE,
            stored.key(),
            stored.publicUrl(),
            normalizedContentType,
            command.bytes().length,
            command.originalFilename(),
            clock.now());
    return items.save(item);
  }

  private static String extensionFor(String contentType) {
    return switch (contentType) {
      case "image/png" -> ".png";
      case "image/jpeg" -> ".jpg";
      case "image/webp" -> ".webp";
      case "image/gif" -> ".gif";
      default -> "";
    };
  }
}
