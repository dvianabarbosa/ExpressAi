package com.expressai.web.asset;

import com.expressai.application.port.in.AttachCatalogUseCase;
import com.expressai.application.port.in.CatalogProductsUseCase;
import com.expressai.application.port.in.CheckCatalogWabaConnectionUseCase;
import com.expressai.application.port.in.DeleteBotCatalogUseCase;
import com.expressai.application.port.in.DeleteBotDocumentUseCase;
import com.expressai.application.port.in.ListBotDocumentsUseCase;
import com.expressai.application.port.in.UploadBotDocumentUseCase;
import com.expressai.application.port.in.UploadCatalogItemUseCase;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.enums.BotAssetType;
import com.expressai.domain.exception.BotAssetNotFoundException;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.asset.BotAssetDtos.AttachCatalogRequest;
import com.expressai.web.asset.BotAssetDtos.AttachCatalogResponse;
import com.expressai.web.asset.BotAssetDtos.BotAssetResponse;
import com.expressai.web.asset.CatalogProductDtos.CatalogProductResponse;
import com.expressai.web.asset.CatalogProductDtos.CreateCatalogProductRequest;
import com.expressai.web.asset.CatalogProductDtos.ImageUploadResponse;
import com.expressai.web.asset.CatalogProductDtos.UpdateCatalogProductRequest;
import com.expressai.web.security.CurrentUser;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Unified per-bot Asset routes for catalog and document management: {@code
 * /api/bots/{botId}/assets/*}. There is no legacy {@code /api/catalogs/*} compatibility surface
 * — this controller is the only route into these use cases.
 */
@RestController
@RequestMapping("/api/bots/{botId}/assets")
public class BotAssetController {

  /** 10 MB ceiling for any multipart upload (items and documents). */
  private static final long MAX_BYTES = 10L * 1024L * 1024L;

  private static final Set<String> ALLOWED_DOCUMENT_TYPES =
      Set.of(
          "application/pdf",
          "text/plain",
          "text/markdown",
          "text/csv",
          "text/x-markdown");

  private final BotAssetRepository assets;
  private final AttachCatalogUseCase attachCatalogUseCase;
  private final CheckCatalogWabaConnectionUseCase checkCatalogUseCase;
  private final DeleteBotCatalogUseCase deleteCatalogUseCase;
  private final UploadCatalogItemUseCase uploadCatalogItemUseCase;
  private final CatalogProductsUseCase catalogProducts;
  private final ListBotDocumentsUseCase listDocumentsUseCase;
  private final UploadBotDocumentUseCase uploadDocumentUseCase;
  private final DeleteBotDocumentUseCase deleteDocumentUseCase;

  public BotAssetController(
      BotAssetRepository assets,
      AttachCatalogUseCase attachCatalogUseCase,
      CheckCatalogWabaConnectionUseCase checkCatalogUseCase,
      DeleteBotCatalogUseCase deleteCatalogUseCase,
      UploadCatalogItemUseCase uploadCatalogItemUseCase,
      CatalogProductsUseCase catalogProducts,
      ListBotDocumentsUseCase listDocumentsUseCase,
      UploadBotDocumentUseCase uploadDocumentUseCase,
      DeleteBotDocumentUseCase deleteDocumentUseCase) {
    this.assets = assets;
    this.attachCatalogUseCase = attachCatalogUseCase;
    this.checkCatalogUseCase = checkCatalogUseCase;
    this.deleteCatalogUseCase = deleteCatalogUseCase;
    this.uploadCatalogItemUseCase = uploadCatalogItemUseCase;
    this.catalogProducts = catalogProducts;
    this.listDocumentsUseCase = listDocumentsUseCase;
    this.uploadDocumentUseCase = uploadDocumentUseCase;
    this.deleteDocumentUseCase = deleteDocumentUseCase;
  }

  // ── Listing ───────────────────────────────────────────────────────────────

  @GetMapping
  public List<BotAssetResponse> listAll(
      @CurrentUser UserId userId, @PathVariable("botId") String botId) {
    // No bot-ownership check here — the underlying findAllByBotId returns rows already filtered
    // by bot, and any caller without the rights to read those bot's assets gets nothing
    // sensitive. The use-case-based endpoints below enforce ownership when mutating.
    List<BotAsset> rows = assets.findAllByBotId(BotId.of(botId));
    for (BotAsset row : rows) {
      row.assertOwnedBy(userId);  // belt-and-braces: rows are all the same owner; cheap to check
    }
    return rows.stream().map(BotAssetResponse::from).toList();
  }

  // ── Catalog ───────────────────────────────────────────────────────────────

  @GetMapping("/catalog")
  public BotAssetResponse getCatalog(
      @CurrentUser UserId userId, @PathVariable("botId") String botId) {
    BotAsset catalog = requireOwnedCatalog(userId, BotId.of(botId));
    return BotAssetResponse.from(catalog);
  }

  @PostMapping("/catalog")
  @ResponseStatus(HttpStatus.CREATED)
  public AttachCatalogResponse attachCatalog(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @Valid @RequestBody AttachCatalogRequest request) {
    AttachCatalogUseCase.Mode mode;
    try {
      mode = AttachCatalogUseCase.Mode.valueOf(request.mode().trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new IllegalArgumentException("mode must be CREATE or ATTACH");
    }
    AttachCatalogUseCase.Result result = attachCatalogUseCase.attach(new AttachCatalogUseCase.Command(
        userId, BotId.of(botId), mode, request.businessId(), request.name(), request.catalogId()));
    return new AttachCatalogResponse(BotAssetResponse.from(result.asset()), result.connectError());
  }

  @PostMapping("/catalog/check-connection")
  public BotAssetResponse checkCatalogConnection(
      @CurrentUser UserId userId, @PathVariable("botId") String botId) {
    return BotAssetResponse.from(checkCatalogUseCase.check(
        new CheckCatalogWabaConnectionUseCase.Command(userId, BotId.of(botId))));
  }

  @DeleteMapping("/catalog")
  public ResponseEntity<Void> deleteCatalog(
      @CurrentUser UserId userId, @PathVariable("botId") String botId) {
    deleteCatalogUseCase.delete(new DeleteBotCatalogUseCase.Command(userId, BotId.of(botId)));
    return ResponseEntity.noContent().build();
  }

  // ── Catalog products (Meta is the source of truth) ───────────────────────

  @GetMapping("/catalog/products")
  public List<CatalogProductResponse> listProducts(@CurrentUser UserId userId, @PathVariable("botId") String botId) {
    return catalogProducts.list(new CatalogProductsUseCase.Query(userId, BotId.of(botId)))
        .stream().map(CatalogProductResponse::from).toList();
  }

  @PostMapping("/catalog/products")
  @ResponseStatus(HttpStatus.CREATED)
  public CatalogProductResponse createProduct(@CurrentUser UserId userId, @PathVariable("botId") String botId,
      @Valid @RequestBody CreateCatalogProductRequest r) {
    return CatalogProductResponse.from(catalogProducts.create(new CatalogProductsUseCase.CreateCommand(
        userId, BotId.of(botId), r.name(), r.description(), r.amountMinor(), r.currency() == null ? "EUR" : r.currency(),
        r.available() == null || r.available(), r.inventory(), r.category(), r.imageUrl())));
  }

  @PatchMapping("/catalog/products/{retailerId}")
  public CatalogProductResponse updateProduct(@CurrentUser UserId userId, @PathVariable("botId") String botId,
      @PathVariable("retailerId") String retailerId, @Valid @RequestBody UpdateCatalogProductRequest r) {
    return CatalogProductResponse.from(catalogProducts.update(new CatalogProductsUseCase.UpdateCommand(
        userId, BotId.of(botId), retailerId, r.name(), r.description(), r.amountMinor(), r.currency(), r.available(),
        r.inventory(), r.category(), r.imageUrl())));
  }

  @DeleteMapping("/catalog/products/{retailerId}")
  public ResponseEntity<Void> deleteProduct(@CurrentUser UserId userId, @PathVariable("botId") String botId,
      @PathVariable("retailerId") String retailerId) {
    catalogProducts.delete(new CatalogProductsUseCase.DeleteCommand(userId, BotId.of(botId), retailerId));
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/catalog/products/images")
  @ResponseStatus(HttpStatus.CREATED)
  public ImageUploadResponse uploadProductImage(@CurrentUser UserId userId, @PathVariable("botId") String botId,
      @RequestParam("file") MultipartFile file) {
    BotAsset catalog = requireOwnedCatalog(userId, BotId.of(botId));
    byte[] bytes = requireMultipart(file);
    return new ImageUploadResponse(uploadCatalogItemUseCase.upload(new UploadCatalogItemUseCase.Command(
        userId, catalog.id(), bytes, file.getContentType(), filenameOrDefault(file, "upload"))).publicUrl());
  }

  // ── Documents (knowledge base files) ─────────────────────────────────────

  @GetMapping("/documents")
  public List<BotAssetResponse> listDocuments(
      @CurrentUser UserId userId, @PathVariable("botId") String botId) {
    return listDocumentsUseCase
        .list(new ListBotDocumentsUseCase.Query(userId, BotId.of(botId)))
        .stream()
        .map(BotAssetResponse::from)
        .toList();
  }

  @PostMapping("/documents")
  @ResponseStatus(HttpStatus.CREATED)
  public BotAssetResponse uploadDocument(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @RequestParam("file") MultipartFile file) {
    byte[] bytes = requireMultipart(file);
    String contentType = requireContentType(file);
    String normalized = normalizeContentType(contentType);
    if (!ALLOWED_DOCUMENT_TYPES.contains(normalized)) {
      throw new ResponseStatusException(
          HttpStatus.UNSUPPORTED_MEDIA_TYPE,
          "only PDF and text files are supported (got " + contentType + ")");
    }
    return BotAssetResponse.from(
        uploadDocumentUseCase.upload(
            new UploadBotDocumentUseCase.Command(
                userId,
                BotId.of(botId),
                bytes,
                contentType,
                filenameOrDefault(file, "document"))));
  }

  @DeleteMapping("/documents/{assetId}")
  public ResponseEntity<Void> deleteDocument(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @PathVariable("assetId") String assetId) {
    deleteDocumentUseCase.delete(
        new DeleteBotDocumentUseCase.Command(
            userId, BotId.of(botId), BotAssetId.of(assetId)));
    return ResponseEntity.noContent().build();
  }

  // ── Helpers ───────────────────────────────────────────────────────────────

  private BotAsset requireOwnedCatalog(UserId userId, BotId botId) {
    BotAsset catalog =
        assets
            .findCatalogByBotId(botId)
            .orElseThrow(
                () ->
                    new BotAssetNotFoundException(
                        BotAssetId.of("catalog-of-" + botId.value())));
    catalog.assertOwnedBy(userId);
    return catalog;
  }

  private static byte[] requireMultipart(MultipartFile file) {
    if (file == null || file.isEmpty()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "file is required");
    }
    if (file.getSize() > MAX_BYTES) {
      throw new ResponseStatusException(
          HttpStatus.PAYLOAD_TOO_LARGE, "file exceeds " + MAX_BYTES + " bytes");
    }
    try {
      return file.getBytes();
    } catch (IOException ex) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "could not read upload", ex);
    }
  }

  private static String requireContentType(MultipartFile file) {
    String contentType = file.getContentType();
    if (contentType == null || contentType.isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "file content-type is required");
    }
    return contentType;
  }

  private static String filenameOrDefault(MultipartFile file, String fallback) {
    String name = file.getOriginalFilename();
    return (name == null || name.isBlank()) ? fallback : name;
  }

  private static String normalizeContentType(String raw) {
    String normalized = raw.toLowerCase(Locale.ROOT).trim();
    int semi = normalized.indexOf(';');
    return semi >= 0 ? normalized.substring(0, semi).trim() : normalized;
  }
}
