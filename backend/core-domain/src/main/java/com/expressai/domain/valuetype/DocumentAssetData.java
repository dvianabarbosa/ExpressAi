package com.expressai.domain.valuetype;

/**
 * Payload of a DOCUMENT-type {@link com.expressai.domain.entity.BotAsset}. The original binary
 * lives in object storage ({@link #storageKey} / {@link #publicUrl}); {@link #extractedText} is
 * cached so the LLM can ground responses without re-parsing the file on every inbound message.
 */
public record DocumentAssetData(
    String storageKey,
    String publicUrl,
    String contentType,
    long sizeBytes,
    String originalFilename,
    String extractedText)
    implements BotAssetData {

  public DocumentAssetData {
    if (storageKey == null || storageKey.isBlank()) {
      throw new IllegalArgumentException("storageKey must not be blank");
    }
    if (publicUrl == null || publicUrl.isBlank()) {
      throw new IllegalArgumentException("publicUrl must not be blank");
    }
    if (contentType == null || contentType.isBlank()) {
      throw new IllegalArgumentException("contentType must not be blank");
    }
    if (sizeBytes < 0) {
      throw new IllegalArgumentException("sizeBytes must not be negative");
    }
    if (originalFilename == null || originalFilename.isBlank()) {
      throw new IllegalArgumentException("originalFilename must not be blank");
    }
    extractedText = extractedText == null ? "" : extractedText;
  }
}
