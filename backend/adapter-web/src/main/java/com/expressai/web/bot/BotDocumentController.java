package com.expressai.web.bot;

import com.expressai.application.port.in.DeleteBotDocumentUseCase;
import com.expressai.application.port.in.ListBotDocumentsUseCase;
import com.expressai.application.port.in.UploadBotDocumentUseCase;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.bot.BotDocumentDtos.BotDocumentResponse;
import com.expressai.web.security.CurrentUser;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Legacy knowledge-document routes. New code should prefer
 * {@code /api/bots/{id}/assets/documents} on
 * {@link com.expressai.web.asset.BotAssetController}.
 */
@RestController
@RequestMapping("/api/bots/{botId}/documents")
public class BotDocumentController {

  /** 10 MB ceiling, matches catalog items. Larger uploads should switch to a presigned-PUT flow. */
  private static final long MAX_BYTES = 10L * 1024L * 1024L;

  private static final Set<String> ALLOWED_TYPES =
      Set.of(
          "application/pdf",
          "text/plain",
          "text/markdown",
          "text/csv",
          "text/x-markdown");

  private final UploadBotDocumentUseCase uploadUseCase;
  private final ListBotDocumentsUseCase listUseCase;
  private final DeleteBotDocumentUseCase deleteUseCase;

  public BotDocumentController(
      UploadBotDocumentUseCase uploadUseCase,
      ListBotDocumentsUseCase listUseCase,
      DeleteBotDocumentUseCase deleteUseCase) {
    this.uploadUseCase = uploadUseCase;
    this.listUseCase = listUseCase;
    this.deleteUseCase = deleteUseCase;
  }

  @GetMapping
  public List<BotDocumentResponse> list(
      @CurrentUser UserId userId, @PathVariable("botId") String botId) {
    return listUseCase
        .list(new ListBotDocumentsUseCase.Query(userId, BotId.of(botId)))
        .stream()
        .map(BotDocumentResponse::from)
        .toList();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public BotDocumentResponse upload(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @RequestParam("file") MultipartFile file) {
    if (file == null || file.isEmpty()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "file is required");
    }
    if (file.getSize() > MAX_BYTES) {
      throw new ResponseStatusException(
          HttpStatus.PAYLOAD_TOO_LARGE, "file exceeds " + MAX_BYTES + " bytes");
    }
    String contentType = file.getContentType();
    if (contentType == null || contentType.isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "file content-type is required");
    }
    String normalizedType = normalizeContentType(contentType);
    if (!ALLOWED_TYPES.contains(normalizedType)) {
      throw new ResponseStatusException(
          HttpStatus.UNSUPPORTED_MEDIA_TYPE,
          "only PDF and text files are supported (got " + contentType + ")");
    }
    String filename = file.getOriginalFilename();
    if (filename == null || filename.isBlank()) {
      filename = "document";
    }
    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (IOException ex) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "could not read upload", ex);
    }

    BotAsset asset =
        uploadUseCase.upload(
            new UploadBotDocumentUseCase.Command(
                userId, BotId.of(botId), bytes, contentType, filename));
    return BotDocumentResponse.from(asset);
  }

  @DeleteMapping("/{documentId}")
  public ResponseEntity<Void> delete(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @PathVariable("documentId") String documentId) {
    deleteUseCase.delete(
        new DeleteBotDocumentUseCase.Command(
            userId, BotId.of(botId), BotAssetId.of(documentId)));
    return ResponseEntity.noContent().build();
  }

  private static String normalizeContentType(String raw) {
    String normalized = raw.toLowerCase(Locale.ROOT).trim();
    int semi = normalized.indexOf(';');
    return semi >= 0 ? normalized.substring(0, semi).trim() : normalized;
  }
}
