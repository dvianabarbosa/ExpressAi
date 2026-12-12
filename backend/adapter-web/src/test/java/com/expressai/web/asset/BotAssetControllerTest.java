package com.expressai.web.asset;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.AttachCatalogUseCase;
import com.expressai.application.port.in.CatalogProductsUseCase;
import com.expressai.application.port.in.CheckCatalogWabaConnectionUseCase;
import com.expressai.application.port.in.DeleteBotCatalogUseCase;
import com.expressai.application.port.in.DeleteBotDocumentUseCase;
import com.expressai.application.port.in.ListBotDocumentsUseCase;
import com.expressai.application.port.in.UploadBotDocumentUseCase;
import com.expressai.application.port.in.UploadCatalogItemUseCase;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.entity.CatalogItem;
import com.expressai.domain.enums.CatalogItemType;
import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.exception.CatalogNotAttachedException;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.CatalogItemId;
import com.expressai.domain.id.MetaCatalogId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.CatalogAssetData;
import com.expressai.domain.valuetype.DocumentAssetData;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = BotAssetController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class BotAssetControllerTest {

  private static final UserId USER = UserId.of("u_alice");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final BotAssetId CATALOG_ASSET = BotAssetId.of("ba_1");
  private static final BotAssetId DOCUMENT_ASSET = BotAssetId.of("ba_2");
  private static final Instant NOW = Instant.parse("2026-05-12T10:00:00Z");

  @Autowired MockMvc mvc;

  @MockitoBean BotAssetRepository assets;
  @MockitoBean AttachCatalogUseCase attachCatalogUseCase;
  @MockitoBean CheckCatalogWabaConnectionUseCase checkCatalogUseCase;
  @MockitoBean DeleteBotCatalogUseCase deleteBotCatalogUseCase;
  @MockitoBean UploadCatalogItemUseCase uploadCatalogItemUseCase;
  @MockitoBean CatalogProductsUseCase catalogProducts;
  @MockitoBean ListBotDocumentsUseCase listBotDocumentsUseCase;
  @MockitoBean UploadBotDocumentUseCase uploadBotDocumentUseCase;
  @MockitoBean DeleteBotDocumentUseCase deleteBotDocumentUseCase;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @BeforeEach
  void authenticate() {
    AuthenticatedUser principal =
        new AuthenticatedUser(USER, "alice@example.com", "$h", true, List.of());
    SecurityContext ctx = SecurityContextHolder.createEmptyContext();
    ctx.setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    SecurityContextHolder.setContext(ctx);
  }

  private BotAsset catalogAsset() {
    return BotAsset.createCatalog(
        CATALOG_ASSET,
        BOT_ID,
        USER,
        "Mi'u",
        new CatalogAssetData(MetaCatalogId.of("9876543210"), "biz-42", CatalogOrigin.CREATED, null),
        NOW);
  }

  private BotAsset documentAsset() {
    return BotAsset.createDocument(
        DOCUMENT_ASSET,
        BOT_ID,
        USER,
        "menu.pdf",
        new DocumentAssetData(
            "bots/u_alice/menu.pdf",
            "https://b.s3.eu-west-1.amazonaws.com/bots/u_alice/menu.pdf",
            "application/pdf",
            2048L,
            "menu.pdf",
            ""),
        NOW);
  }

  @Test
  void listAllReturnsMixedAssetTypes() throws Exception {
    when(assets.findAllByBotId(BOT_ID)).thenReturn(List.of(catalogAsset(), documentAsset()));

    mvc.perform(get("/api/bots/b_1/assets"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].type").value("CATALOG"))
        .andExpect(jsonPath("$[0].catalog.metaCatalogId").value("9876543210"))
        .andExpect(jsonPath("$[0].document").doesNotExist())
        .andExpect(jsonPath("$[1].type").value("DOCUMENT"))
        .andExpect(jsonPath("$[1].document.contentType").value("application/pdf"))
        .andExpect(jsonPath("$[1].catalog").doesNotExist());
  }

  @Test
  void getCatalogReturnsBotsCatalogAsset() throws Exception {
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(catalogAsset()));

    mvc.perform(get("/api/bots/b_1/assets/catalog"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("ba_1"))
        .andExpect(jsonPath("$.type").value("CATALOG"))
        .andExpect(jsonPath("$.name").value("Mi'u"))
        .andExpect(jsonPath("$.catalog.businessId").value("biz-42"));
  }

  @Test
  void getCatalogReturns404WhenAbsent() throws Exception {
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.empty());

    mvc.perform(get("/api/bots/b_1/assets/catalog"))
        .andExpect(status().isNotFound());
  }

  @Test
  void attachCatalogReturnsAssetAndConnectError() throws Exception {
    BotAsset asset = BotAsset.createCatalog(CATALOG_ASSET, BOT_ID, USER, "Menú",
        new CatalogAssetData(MetaCatalogId.of("cat-1"), "biz", CatalogOrigin.ATTACHED, null), NOW);
    when(attachCatalogUseCase.attach(any())).thenReturn(new AttachCatalogUseCase.Result(asset, "(#200) no permission"));

    mvc.perform(post("/api/bots/b_1/assets/catalog").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"mode\":\"attach\",\"catalogId\":\"cat-1\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.asset.catalog.metaCatalogId").value("cat-1"))
        .andExpect(jsonPath("$.asset.catalog.origin").value("ATTACHED"))
        .andExpect(jsonPath("$.asset.catalog.wabaConnected").value(false))
        .andExpect(jsonPath("$.connectError").value("(#200) no permission"));
  }

  @Test
  void attachCatalogRejectsUnknownMode() throws Exception {
    mvc.perform(post("/api/bots/b_1/assets/catalog").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"mode\":\"clone\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void checkConnectionReturnsUpdatedAsset() throws Exception {
    BotAsset asset = BotAsset.createCatalog(CATALOG_ASSET, BOT_ID, USER, "Menú",
        new CatalogAssetData(MetaCatalogId.of("cat-1"), "biz", CatalogOrigin.CREATED, NOW), NOW);
    when(checkCatalogUseCase.check(any())).thenReturn(asset);

    mvc.perform(post("/api/bots/b_1/assets/catalog/check-connection").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.catalog.wabaConnected").value(true));
  }

  @Test
  void deleteCatalogReturns204() throws Exception {
    mvc.perform(delete("/api/bots/b_1/assets/catalog").with(csrf()))
        .andExpect(status().isNoContent());

    verify(deleteBotCatalogUseCase).delete(any());
  }

  @Test
  void listDocumentsReturnsDocumentAssets() throws Exception {
    when(listBotDocumentsUseCase.list(any())).thenReturn(List.of(documentAsset()));

    mvc.perform(get("/api/bots/b_1/assets/documents"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value("ba_2"))
        .andExpect(jsonPath("$[0].type").value("DOCUMENT"))
        .andExpect(jsonPath("$[0].document.contentType").value("application/pdf"));
  }

  @Test
  void uploadDocumentReturns201() throws Exception {
    when(uploadBotDocumentUseCase.upload(any())).thenReturn(documentAsset());

    MockMultipartFile file =
        new MockMultipartFile("file", "menu.pdf", "application/pdf",
            new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 0});

    mvc.perform(multipart("/api/bots/b_1/assets/documents").file(file).with(csrf()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value("ba_2"))
        .andExpect(jsonPath("$.type").value("DOCUMENT"));
  }

  @Test
  void uploadDocumentReturns415WhenContentTypeUnsupported() throws Exception {
    MockMultipartFile file =
        new MockMultipartFile("file", "x.bin", "application/octet-stream",
            new byte[] {1, 2, 3, 4});

    mvc.perform(multipart("/api/bots/b_1/assets/documents").file(file).with(csrf()))
        .andExpect(status().isUnsupportedMediaType());
  }

  @Test
  void deleteDocumentReturns204() throws Exception {
    mvc.perform(delete("/api/bots/b_1/assets/documents/ba_2").with(csrf()))
        .andExpect(status().isNoContent());

    verify(deleteBotDocumentUseCase).delete(any());
  }

  @Test
  void listProductsReturnsCatalogProducts() throws Exception {
    when(catalogProducts.list(any())).thenReturn(List.of(new CatalogProduct("m1", "lentejas-7f3a", "Lentejas", null, "EUR", 900L,
        "https://img/1.jpg", true, 5, "Lunes")));
    mvc.perform(get("/api/bots/b_1/assets/catalog/products"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].retailerId").value("lentejas-7f3a"))
        .andExpect(jsonPath("$[0].amountMinor").value(900))
        .andExpect(jsonPath("$[0].inventory").value(5));
  }

  @Test
  void createProductDefaultsCurrencyAndAvailability() throws Exception {
    when(catalogProducts.create(any())).thenAnswer(inv -> {
      CatalogProductsUseCase.CreateCommand c = inv.getArgument(0);
      return new CatalogProduct("m1", "x-1234", c.name(), c.description(), c.currency(), c.amountMinor(), c.imageUrl(),
          c.available(), c.inventory(), c.category());
    });
    mvc.perform(post("/api/bots/b_1/assets/catalog/products").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"X\",\"amountMinor\":100,\"imageUrl\":\"https://img/x.jpg\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.currency").value("EUR"))
        .andExpect(jsonPath("$.available").value(true));
  }

  @Test
  void productEndpointsAre404WithoutCatalog() throws Exception {
    doThrow(new CatalogNotAttachedException(BOT_ID)).when(catalogProducts).delete(any());
    mvc.perform(delete("/api/bots/b_1/assets/catalog/products/x-1").with(csrf()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("catalog_not_attached"));
  }

  @Test
  void productImageUploadReturnsUrl() throws Exception {
    BotAsset asset = BotAsset.createCatalog(CATALOG_ASSET, BOT_ID, USER, "Menú",
        new CatalogAssetData(MetaCatalogId.of("cat-1"), "biz", CatalogOrigin.CREATED, null), NOW);
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(asset));
    when(uploadCatalogItemUseCase.upload(any())).thenReturn(CatalogItem.create(CatalogItemId.of("ci"), CATALOG_ASSET, USER,
        CatalogItemType.IMAGE, "k", "https://cdn/ci.png", "image/png", 3, "a.png", NOW));
    mvc.perform(multipart("/api/bots/b_1/assets/catalog/products/images")
            .file(new MockMultipartFile("file", "a.png", "image/png", new byte[] {1, 2, 3}))
            .with(csrf()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.url").value("https://cdn/ci.png"));
  }

  @Test
  void updateProductAppliesPatchAndReturnsUpdated() throws Exception {
    when(catalogProducts.update(any())).thenAnswer(inv -> {
      CatalogProductsUseCase.UpdateCommand c = inv.getArgument(0);
      return new CatalogProduct("m1", c.retailerId(), "Lentejas", "Con arroz", "EUR", c.amountMinor(), "https://img/1.jpg",
          true, 5, "Lunes");
    });
    mvc.perform(patch("/api/bots/b_1/assets/catalog/products/lentejas-7f3a").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"amountMinor\":950}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.retailerId").value("lentejas-7f3a"))
        .andExpect(jsonPath("$.amountMinor").value(950));
  }

  @Test
  void deleteProductReturns204() throws Exception {
    mvc.perform(delete("/api/bots/b_1/assets/catalog/products/lentejas-7f3a").with(csrf()))
        .andExpect(status().isNoContent());

    verify(catalogProducts).delete(any());
  }

  @Test
  void allRoutesRequireAuthentication() throws Exception {
    SecurityContextHolder.clearContext();

    mvc.perform(get("/api/bots/b_1/assets")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/bots/b_1/assets/catalog")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/bots/b_1/assets/documents")).andExpect(status().isUnauthorized());
  }
}
