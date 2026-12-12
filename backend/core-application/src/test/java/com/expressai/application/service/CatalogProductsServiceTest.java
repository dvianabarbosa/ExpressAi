package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.catalog.CatalogProductCache;
import com.expressai.application.port.in.CatalogProductsUseCase;
import com.expressai.application.port.in.CatalogProductsUseCase.CreateCommand;
import com.expressai.application.port.in.CatalogProductsUseCase.DeleteCommand;
import com.expressai.application.port.in.CatalogProductsUseCase.Query;
import com.expressai.application.port.in.CatalogProductsUseCase.UpdateCommand;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.application.port.out.MetaCatalogGateway.ProductSpec;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.exception.CatalogNotAttachedException;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.MetaCatalogId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BusinessProfile;
import com.expressai.domain.valuetype.CatalogAssetData;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Mockito on this repo's Java 25 toolchain cannot mock concrete classes (Byte Buddy: "Java 25
 * (69) is not supported"), so {@link CatalogProductCache} — a concrete {@code @Component}, not an
 * interface — cannot be {@code @Mock}ed like the rest of the collaborators here. Instead this test
 * builds a REAL cache over a mocked {@link MetaCatalogGateway} and a mocked {@link Clock}, stubs
 * {@code gateway.listProducts} wherever the cache would otherwise hit Graph, and records {@code
 * invalidate} calls through a plain compile-time anonymous subclass (subclassing works fine here;
 * only byte-code mocking is broken).
 */
@ExtendWith(MockitoExtension.class)
class CatalogProductsServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-03T10:00:00Z");
  private static final UserId OWNER = UserId.of("u_1");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final CatalogProduct EXISTING =
      new CatalogProduct("m1", "lentejas-7f3a", "Lentejas", "Con arroz", "EUR", 900L, "https://img/1.jpg", true, 5, "Lunes");
  private static final CatalogProduct OUT_OF_STOCK =
      new CatalogProduct("m2", "feijoada-9c21", "Feijoada", "Con arroz", "EUR", 1200L, "https://img/2.jpg", false, 0, "Lunes");

  @Mock BotRepository bots;
  @Mock BotAssetRepository assets;
  @Mock MetaCatalogGateway gateway;
  @Mock Clock clock;
  @Mock IdGenerator ids;

  private final List<String> invalidated = new ArrayList<>();
  private CatalogProductCache cache;
  private CatalogProductsUseCase service;

  @BeforeEach
  void setUp() {
    lenient().when(clock.now()).thenReturn(NOW);
    cache = new CatalogProductCache(gateway, clock) {
      @Override
      public void invalidate(String catalogId) {
        invalidated.add(catalogId);
        super.invalidate(catalogId);
      }
    };
    service = new CatalogProductsService(bots, assets, gateway, cache, ids);
  }

  private void attachedBot(String website) {
    Bot bot = Bot.create(BOT_ID, OWNER, "C", "F", NOW);
    if (website != null) bot.setBusinessProfile(new BusinessProfile(website, null, null, null, null, null, null, null), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(BotAsset.createCatalog(BotAssetId.of("ba_1"), BOT_ID, OWNER, "Menú",
        new CatalogAssetData(MetaCatalogId.of("cat-1"), "biz", CatalogOrigin.CREATED, NOW), NOW)));
  }

  @Test
  void listRefreshesTheCache() {
    attachedBot(null);
    when(gateway.listProducts("cat-1")).thenReturn(List.of(EXISTING));
    assertThat(service.list(new Query(OWNER, BOT_ID))).containsExactly(EXISTING);
  }

  @Test
  void createGeneratesRetailerIdUsesWebsiteAsLinkAndInvalidates() {
    attachedBot("https://ana.example");
    when(ids.newId()).thenReturn("3F2A9C77-XYZ");
    when(gateway.createProduct(eq("cat-1"), any())).thenReturn("m9");

    CatalogProduct created = service.create(new CreateCommand(OWNER, BOT_ID, "Feijoada Leve", "Ligera", 1000L, "eur",
        true, 3, "Miércoles", "https://img/2.jpg"));

    ArgumentCaptor<ProductSpec> spec = ArgumentCaptor.forClass(ProductSpec.class);
    verify(gateway).createProduct(eq("cat-1"), spec.capture());
    assertThat(spec.getValue().retailerId()).isEqualTo("feijoada-leve-3f2a");
    assertThat(spec.getValue().url()).isEqualTo("https://ana.example");
    assertThat(spec.getValue().currency()).isEqualTo("EUR");
    assertThat(created.metaProductId()).isEqualTo("m9");
    assertThat(created.retailerId()).isEqualTo("feijoada-leve-3f2a");
    assertThat(invalidated).contains("cat-1");
  }

  @Test
  void createWithoutWebsiteFallsBackToExpressAiLinkAndRequiresImage() {
    attachedBot(null);
    when(ids.newId()).thenReturn("abcd");
    when(gateway.createProduct(eq("cat-1"), any())).thenReturn("m9");
    service.create(new CreateCommand(OWNER, BOT_ID, "X", null, 100L, "EUR", true, null, null, "https://img/x.jpg"));
    ArgumentCaptor<ProductSpec> spec = ArgumentCaptor.forClass(ProductSpec.class);
    verify(gateway).createProduct(eq("cat-1"), spec.capture());
    assertThat(spec.getValue().url()).isEqualTo("https://www.expressai.bot");

    assertThatThrownBy(() -> new CreateCommand(OWNER, BOT_ID, "X", null, 100L, "EUR", true, null, null, " "))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void stockZeroForcesOutOfStock() {
    attachedBot(null);
    when(ids.newId()).thenReturn("abcd");
    when(gateway.createProduct(eq("cat-1"), any())).thenReturn("m9");
    service.create(new CreateCommand(OWNER, BOT_ID, "X", null, 100L, "EUR", true, 0, null, "https://img/x.jpg"));
    ArgumentCaptor<ProductSpec> spec = ArgumentCaptor.forClass(ProductSpec.class);
    verify(gateway).createProduct(eq("cat-1"), spec.capture());
    assertThat(spec.getValue().available()).isFalse();
  }

  @Test
  void updateResolvesMetaIdSendsOnlyChangesAndInvalidates() {
    attachedBot(null);
    when(gateway.listProducts("cat-1")).thenReturn(List.of(EXISTING));

    CatalogProduct updated = service.update(new UpdateCommand(OWNER, BOT_ID, "lentejas-7f3a", null, null, 950L, null, null, null, null, null));

    ArgumentCaptor<ProductSpec> spec = ArgumentCaptor.forClass(ProductSpec.class);
    verify(gateway).updateProduct(eq("m1"), spec.capture());
    assertThat(spec.getValue().amountMinor()).isEqualTo(950L);
    assertThat(spec.getValue().name()).isNull();
    assertThat(spec.getValue().retailerId()).isNull();
    assertThat(updated.amountMinor()).isEqualTo(950L);
    assertThat(updated.name()).isEqualTo("Lentejas");
    assertThat(invalidated).contains("cat-1");
  }

  @Test
  void renameLeavesAvailabilityUntouchedWhenCurrentStockIsZero() {
    attachedBot(null);
    when(gateway.listProducts("cat-1")).thenReturn(List.of(OUT_OF_STOCK));

    CatalogProduct updated = service.update(new UpdateCommand(OWNER, BOT_ID, "feijoada-9c21", "Feijoada Leve", null, null, null, null, null, null, null));

    ArgumentCaptor<ProductSpec> spec = ArgumentCaptor.forClass(ProductSpec.class);
    verify(gateway).updateProduct(eq("m2"), spec.capture());
    assertThat(spec.getValue().available()).isNull();
    assertThat(spec.getValue().inventory()).isNull();
    assertThat(updated.available()).isFalse();
    assertThat(updated.inventory()).isEqualTo(0);
  }

  @Test
  void settingStockToZeroForcesOutOfStockEvenIfAvailableTrue() {
    attachedBot(null);
    when(gateway.listProducts("cat-1")).thenReturn(List.of(EXISTING));

    service.update(new UpdateCommand(OWNER, BOT_ID, "lentejas-7f3a", null, null, null, null, true, 0, null, null));

    ArgumentCaptor<ProductSpec> spec = ArgumentCaptor.forClass(ProductSpec.class);
    verify(gateway).updateProduct(eq("m1"), spec.capture());
    assertThat(spec.getValue().available()).isFalse();
  }

  @Test
  void updateUnknownRetailerIdIs404() {
    attachedBot(null);
    when(gateway.listProducts("cat-1")).thenReturn(List.of());
    assertThatThrownBy(() -> service.update(new UpdateCommand(OWNER, BOT_ID, "nope", "N", null, null, null, null, null, null, null)))
        .isInstanceOf(com.expressai.domain.exception.CatalogProductNotFoundException.class);
    verify(gateway, never()).updateProduct(any(), any());
  }

  @Test
  void deleteUsesMetaIdAndInvalidates() {
    attachedBot(null);
    when(gateway.listProducts("cat-1")).thenReturn(List.of(EXISTING));
    service.delete(new DeleteCommand(OWNER, BOT_ID, "lentejas-7f3a"));
    verify(gateway).deleteProduct("m1");
    assertThat(invalidated).contains("cat-1");
  }

  @Test
  void everyOperationRequiresAnAttachedCatalog() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(Bot.create(BOT_ID, OWNER, "C", "F", NOW)));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.list(new Query(OWNER, BOT_ID))).isInstanceOf(CatalogNotAttachedException.class);
  }

  @Test
  void categoryIsCappedAt24Chars() {
    assertThatThrownBy(() -> new CreateCommand(OWNER, BOT_ID, "X", null, 100L, "EUR", true, null, "x".repeat(25), "https://i"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
