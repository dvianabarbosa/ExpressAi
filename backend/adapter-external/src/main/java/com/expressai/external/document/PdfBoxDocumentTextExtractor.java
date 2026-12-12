package com.expressai.external.document;

import com.expressai.application.port.out.DocumentTextExtractor;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/**
 * PDFBox-backed text extraction for bot knowledge documents. PDFs go through PDFBox; text
 * formats are decoded as UTF-8. Anything else is rejected so callers never silently lose data.
 */
@Component
public class PdfBoxDocumentTextExtractor implements DocumentTextExtractor {

  private static final String PDF_TYPE = "application/pdf";
  private static final Set<String> TEXT_TYPES =
      Set.of(
          "text/plain",
          "text/markdown",
          "text/csv",
          "text/x-markdown");

  @Override
  public String extract(byte[] bytes, String contentType) {
    String normalized = normalize(contentType);

    if (PDF_TYPE.equals(normalized)) {
      return extractPdf(bytes);
    }
    if (TEXT_TYPES.contains(normalized)) {
      return new String(bytes, StandardCharsets.UTF_8);
    }
    throw new UnsupportedDocumentTypeException(contentType);
  }

  @Override
  public int pageCount(byte[] bytes, String contentType) {
    if (!PDF_TYPE.equals(normalize(contentType))) return 0;
    try (PDDocument doc = Loader.loadPDF(bytes)) {
      return doc.getNumberOfPages();
    } catch (IOException ex) {
      throw new DocumentExtractionException("failed to count PDF pages", ex);
    }
  }

  private static String normalize(String contentType) {
    String normalized = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT).trim();
    int semi = normalized.indexOf(';');
    return semi >= 0 ? normalized.substring(0, semi).trim() : normalized;
  }

  private static String extractPdf(byte[] bytes) {
    try (PDDocument doc = Loader.loadPDF(bytes)) {
      PDFTextStripper stripper = new PDFTextStripper();
      stripper.setSortByPosition(true);
      String text = stripper.getText(doc);
      return text == null ? "" : text;
    } catch (IOException ex) {
      throw new DocumentExtractionException("failed to extract PDF text", ex);
    }
  }
}
