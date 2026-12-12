package com.expressai.application.port.in;

import com.expressai.domain.entity.CatalogItem;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/**
 * Uploads a single image item against a CATALOG-type bot asset the requesting user owns. Bytes
 * are pushed to object storage and a {@link CatalogItem} row is persisted recording the public
 * URL. Replaces the legacy {@code UploadCatalogAssetUseCase}.
 */
public interface UploadCatalogItemUseCase {

  CatalogItem upload(Command command);

  record Command(
      UserId requestingUser,
      BotAssetId catalogAssetId,
      byte[] bytes,
      String contentType,
      String originalFilename) {

    public Command {
      Objects.requireNonNull(requestingUser, "requestingUser");
      Objects.requireNonNull(catalogAssetId, "catalogAssetId");
      Objects.requireNonNull(bytes, "bytes");
      if (bytes.length == 0) {
        throw new IllegalArgumentException("bytes must not be empty");
      }
      if (contentType == null || contentType.isBlank()) {
        throw new IllegalArgumentException("contentType must not be blank");
      }
      if (originalFilename == null || originalFilename.isBlank()) {
        throw new IllegalArgumentException("originalFilename must not be blank");
      }
    }
  }
}
