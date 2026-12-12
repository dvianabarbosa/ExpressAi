package com.expressai.application.catalog;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Component;

/** The one in-process view of a Meta catalog's products. Meta is the source of truth; this is a
 *  5-minute TTL cache so chat, voice, checkout and the public API never hit Graph on the hot path.
 *  Every dashboard write and every stock change calls {@link #invalidate}; the dashboard list
 *  calls {@link #refresh}. A failed fetch never poisons the cache: {@link #products} returns an
 *  empty list and the next call retries. */
@Component
public class CatalogProductCache {

  private static final System.Logger log = System.getLogger(CatalogProductCache.class.getName());
  private static final Duration TTL = Duration.ofMinutes(5);

  private final MetaCatalogGateway gateway;
  private final Clock clock;
  private final ConcurrentMap<String, Entry> entries = new ConcurrentHashMap<>();

  public CatalogProductCache(MetaCatalogGateway gateway, Clock clock) {
    this.gateway = Objects.requireNonNull(gateway);
    this.clock = Objects.requireNonNull(clock);
  }

  public List<CatalogProduct> products(String catalogId) {
    Entry hit = entries.get(catalogId);
    if (hit != null && hit.expiresAt.isAfter(clock.now())) return hit.products;
    try {
      return refresh(catalogId);
    } catch (RuntimeException ex) {
      log.log(System.Logger.Level.WARNING,
          () -> "[catalog-cache] listProducts failed for catalog " + catalogId + ": " + ex.getMessage());
      return List.of();
    }
  }

  public List<CatalogProduct> refresh(String catalogId) {
    List<CatalogProduct> fresh = List.copyOf(gateway.listProducts(catalogId));
    entries.put(catalogId, new Entry(fresh, clock.now().plus(TTL)));
    return fresh;
  }

  public void invalidate(String catalogId) {
    entries.remove(catalogId);
  }

  public Map<String, CatalogProduct> byRetailerId(String catalogId, Collection<String> retailerIds) {
    Map<String, CatalogProduct> found = index(products(catalogId), retailerIds);
    if (found.size() < distinct(retailerIds).size()) {
      try {
        found = index(refresh(catalogId), retailerIds);
      } catch (RuntimeException ex) {
        log.log(System.Logger.Level.WARNING,
            () -> "[catalog-cache] refresh on miss failed for catalog " + catalogId + ": " + ex.getMessage());
      }
    }
    return found;
  }

  private static Map<String, CatalogProduct> index(List<CatalogProduct> products, Collection<String> ids) {
    Map<String, CatalogProduct> out = new LinkedHashMap<>();
    for (CatalogProduct p : products) {
      if (ids.contains(p.retailerId())) out.put(p.retailerId(), p);
    }
    return out;
  }

  private static java.util.Set<String> distinct(Collection<String> ids) {
    return new java.util.HashSet<>(ids);
  }

  private record Entry(List<CatalogProduct> products, Instant expiresAt) {}
}
