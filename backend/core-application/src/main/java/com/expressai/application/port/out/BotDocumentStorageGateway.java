package com.expressai.application.port.out;

import java.util.Objects;

/**
 * Object storage for bot knowledge documents (PDFs and text files). Distinct from
 * {@link ObjectStorageGateway} because documents live in a separate bucket from catalog assets,
 * with a per-bot folder layout — see the S3 adapter for the key structure.
 */
public interface BotDocumentStorageGateway {

  StoredDocument upload(StoredDocumentRequest request);

  /** Fetches the raw bytes for a previously-stored document. Used at LLM-call time to attach
   *  PDFs as native Claude {@code document} content blocks. */
  byte[] download(String storageKey);

  void delete(String storageKey);

  record StoredDocumentRequest(
      byte[] bytes,
      String contentType,
      String botFolder,
      String filename) {

    public StoredDocumentRequest {
      Objects.requireNonNull(bytes, "bytes");
      if (bytes.length == 0) {
        throw new IllegalArgumentException("bytes must not be empty");
      }
      if (contentType == null || contentType.isBlank()) {
        throw new IllegalArgumentException("contentType must not be blank");
      }
      if (botFolder == null || botFolder.isBlank()) {
        throw new IllegalArgumentException("botFolder must not be blank");
      }
      if (botFolder.startsWith("/") || botFolder.endsWith("/")) {
        throw new IllegalArgumentException("botFolder must not start or end with '/'");
      }
      if (filename == null || filename.isBlank()) {
        throw new IllegalArgumentException("filename must not be blank");
      }
    }
  }

  record StoredDocument(String key, String publicUrl) {

    public StoredDocument {
      if (key == null || key.isBlank()) {
        throw new IllegalArgumentException("key must not be blank");
      }
      if (publicUrl == null || publicUrl.isBlank()) {
        throw new IllegalArgumentException("publicUrl must not be blank");
      }
    }
  }
}
