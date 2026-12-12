package com.expressai.application.service;

import com.expressai.application.port.in.DeleteBotDocumentUseCase;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.enums.BotAssetType;
import com.expressai.domain.exception.BotAssetNotFoundException;
import com.expressai.domain.valuetype.DocumentAssetData;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class DeleteBotDocumentService implements DeleteBotDocumentUseCase {

  private final BotAssetRepository assets;
  private final BotDocumentStorageGateway storage;

  public DeleteBotDocumentService(BotAssetRepository assets, BotDocumentStorageGateway storage) {
    this.assets = Objects.requireNonNull(assets, "assets");
    this.storage = Objects.requireNonNull(storage, "storage");
  }

  @Override
  public void delete(Command command) {
    BotAsset asset =
        assets
            .findById(command.documentId())
            .orElseThrow(() -> new BotAssetNotFoundException(command.documentId()));
    asset.assertOwnedBy(command.requestingUser());
    if (asset.type() != BotAssetType.DOCUMENT || !asset.botId().equals(command.botId())) {
      throw new BotAssetNotFoundException(command.documentId());
    }

    DocumentAssetData data = asset.documentData().orElseThrow();
    // S3 deletion is best-effort: if it fails we still remove the row so the document
    // disappears from the user's UI. Orphan bytes are tolerable; an undeletable row is not.
    try {
      storage.delete(data.storageKey());
    } catch (RuntimeException ignored) {
      // background sweep can reconcile if needed
    }
    assets.delete(command.documentId());
  }
}
