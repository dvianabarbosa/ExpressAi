package com.expressai.application.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.domain.exception.MetaCatalogException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CatalogProductCacheTest {

  private static final Instant T0 = Instant.parse("2026-09-03T10:00:00Z");
  private static final CatalogProduct P1 = new CatalogProduct("m1", "sku-1", "One", null, "EUR", 100L, null, true, null, null);
  private static final CatalogProduct P2 = new CatalogProduct("m2", "sku-2", "Two", null, "EUR", 200L, null, true, 3, "Cat");

  private MetaCatalogGateway gateway;
  private Clock clock;
  private CatalogProductCache cache;

  @BeforeEach
  void setUp() {
    gateway = mock(MetaCatalogGateway.class);
    clock = mock(Clock.class);
    when(clock.now()).thenReturn(T0);
    cache = new CatalogProductCache(gateway, clock);
  }

  @Test
  void servesFromCacheWithinTtlAndRefetchesAfter() {
    when(gateway.listProducts("c1")).thenReturn(List.of(P1));
    cache.products("c1");
    cache.products("c1");
    verify(gateway, times(1)).listProducts("c1");

    when(clock.now()).thenReturn(T0.plusSeconds(301));
    cache.products("c1");
    verify(gateway, times(2)).listProducts("c1");
  }

  @Test
  void productsSoftFailsToEmptyAndDoesNotPoisonTheCache() {
    when(gateway.listProducts("c1")).thenThrow(new MetaCatalogException("down", null)).thenReturn(List.of(P1));
    assertThat(cache.products("c1")).isEmpty();
    assertThat(cache.products("c1")).containsExactly(P1);
  }

  @Test
  void invalidateForcesTheNextReadToHitMeta() {
    when(gateway.listProducts("c1")).thenReturn(List.of(P1));
    cache.products("c1");
    cache.invalidate("c1");
    cache.products("c1");
    verify(gateway, times(2)).listProducts("c1");
  }

  @Test
  void byRetailerIdRefreshesOnceWhenAnIdIsMissing() {
    when(gateway.listProducts("c1")).thenReturn(List.of(P1)).thenReturn(List.of(P1, P2));
    Map<String, CatalogProduct> found = cache.byRetailerId("c1", List.of("sku-1", "sku-2"));
    assertThat(found).containsKeys("sku-1", "sku-2");
    verify(gateway, times(2)).listProducts("c1");
  }

  @Test
  void byRetailerIdDoesNotRefreshWhenAllIdsAreCached() {
    when(gateway.listProducts("c1")).thenReturn(List.of(P1, P2));
    cache.byRetailerId("c1", List.of("sku-2"));
    cache.byRetailerId("c1", List.of("sku-1", "sku-2"));
    verify(gateway, times(1)).listProducts("c1");
  }
}
