package com.expressai.application.port.out;

/**
 * Extracts plain text from an uploaded knowledge document. Extraction happens once at upload
 * time so per-message reasoning does not have to re-parse files.
 */
public interface DocumentTextExtractor {

  /**
   * @param bytes raw file bytes
   * @param contentType MIME type (e.g. {@code application/pdf}, {@code text/plain})
   * @return extracted plain text (may be empty if the file has no extractable text)
   * @throws UnsupportedDocumentTypeException if {@code contentType} is not supported
   * @throws DocumentExtractionException if extraction fails for a supported type
   */
  String extract(byte[] bytes, String contentType);

  /** PDF page count. Returns 0 for non-PDF content types (text formats have no concept of
   *  pages). Used to decide whether a PDF can ride as a native Claude document block (≤100
   *  pages) or must be extracted to text instead. */
  int pageCount(byte[] bytes, String contentType);

  final class UnsupportedDocumentTypeException extends RuntimeException {
    public UnsupportedDocumentTypeException(String contentType) {
      super("Unsupported document content type: " + contentType);
    }
  }

  final class DocumentExtractionException extends RuntimeException {
    public DocumentExtractionException(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
