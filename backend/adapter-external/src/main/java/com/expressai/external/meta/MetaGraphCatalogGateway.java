package com.expressai.external.meta;

import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.domain.exception.MetaCatalogException;
import com.expressai.domain.id.MetaCatalogId;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriUtils;

/**
 * Adapter against Meta's Commerce Catalog API
 * (https://developers.facebook.com/docs/marketing-api/catalog/guides/catalog).
 *
 * <p>Endpoints used:
 * <ul>
 *   <li>{@code POST /{version}/{business_id}/owned_product_catalogs} — create a catalog
 *   <li>{@code GET /{version}/{catalog_id}?fields=id,name,business} — catalog lookup
 *   <li>{@code GET /{version}/{catalog_id}/products} — list / look up products
 *   <li>{@code POST /{version}/{catalog_id}/products} — create a product
 *   <li>{@code POST /{version}/{meta_product_id}} — update a product / set inventory
 *   <li>{@code DELETE /{version}/{meta_product_id}} — delete a product
 *   <li>{@code POST/DELETE/GET /{version}/{waba_id}/product_catalogs} — connect/disconnect/list
 *       a WABA's catalogs
 * </ul>
 */
@Component
public class MetaGraphCatalogGateway implements MetaCatalogGateway {

  private static final Logger log = LoggerFactory.getLogger(MetaGraphCatalogGateway.class);

  private static final String PRODUCT_FIELDS =
      "id,retailer_id,name,description,price,currency,availability,inventory,image_url,product_type";

  private final RestClient client;
  private final String apiVersion;

  public MetaGraphCatalogGateway(
      RestClient metaCatalogRestClient,
      @Value("${expressai.meta.catalog.api-version:v21.0}") String apiVersion) {
    this.client = Objects.requireNonNull(metaCatalogRestClient, "metaCatalogRestClient");
    this.apiVersion = apiVersion;
  }

  @Override
  public MetaCatalogId createCatalog(String businessId, String name) {
    requireNonBlank(businessId, "businessId");
    requireNonBlank(name, "name");
    GraphIdResponse response = call(() -> client
        .post()
        .uri("/{version}/{businessId}/owned_product_catalogs", apiVersion, businessId)
        .body(Map.of("name", name))
        .retrieve()
        .body(GraphIdResponse.class));
    return MetaCatalogId.of(extractId(response, "owned_product_catalogs"));
  }

  @Override
  public CatalogInfo getCatalog(String catalogId) {
    requireNonBlank(catalogId, "catalogId");
    GraphCatalog c = call(() -> client.get()
        .uri("/{version}/{catalogId}?fields=id,name,business", apiVersion, catalogId)
        .retrieve().body(GraphCatalog.class));
    if (c == null || c.id == null) {
      throw new MetaCatalogException("Meta returned no catalog for " + catalogId, null);
    }
    return new CatalogInfo(c.id, c.name, c.business == null ? null : c.business.id);
  }

  @Override
  public List<CatalogProduct> listProducts(String catalogId) {
    requireNonBlank(catalogId, "catalogId");
    List<CatalogProduct> out = new ArrayList<>();
    // Unlike the other query params in this class (built via UriUtils.encodeQueryParam, which
    // leaves ',' unescaped since it's an RFC 3986 sub-delim), the comma-joined fields list here
    // needs every comma escaped as %2C to match how Meta's own client libraries encode it.
    String nextUrl = "/" + enc(apiVersion) + "/" + enc(catalogId) + "/products?fields="
        + URLEncoder.encode(PRODUCT_FIELDS, StandardCharsets.UTF_8) + "&limit=100";
    int safetyPages = 0;
    while (nextUrl != null && safetyPages++ < 50) {
      String uriPath = stripGraphHost(nextUrl);
      GraphProductPage page =
          call(() -> client.get().uri(URI.create(uriPath)).retrieve().body(GraphProductPage.class));
      if (page == null || page.data == null) break;
      for (GraphProduct gp : page.data) {
        CatalogProduct parsed = toCatalogProduct(gp);
        if (parsed != null) out.add(parsed);
      }
      nextUrl = page.paging != null ? page.paging.next : null;
    }
    return out;
  }

  @Override
  public String createProduct(String catalogId, ProductSpec spec) {
    requireNonBlank(catalogId, "catalogId");
    Map<String, Object> body = productBody(spec);
    GraphIdResponse r = call(() -> client.post().uri("/{version}/{catalogId}/products", apiVersion, catalogId)
        .body(body).retrieve().body(GraphIdResponse.class));
    return extractId(r, "products");
  }

  @Override
  public void updateProduct(String metaProductId, ProductSpec spec) {
    requireNonBlank(metaProductId, "metaProductId");
    Map<String, Object> body = productBody(spec);
    if (body.isEmpty()) return;
    call(() -> client.post().uri("/{version}/{id}", apiVersion, metaProductId)
        .body(body).retrieve().toBodilessEntity());
  }

  @Override
  public void deleteProduct(String metaProductId) {
    requireNonBlank(metaProductId, "metaProductId");
    call(() -> client.delete().uri("/{version}/{id}", apiVersion, metaProductId)
        .retrieve().toBodilessEntity());
  }

  @Override
  public void setInventory(String metaProductId, int inventory, boolean available) {
    requireNonBlank(metaProductId, "metaProductId");
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("inventory", inventory);
    body.put("availability", available ? "in stock" : "out of stock");
    call(() -> client.post().uri("/{version}/{id}", apiVersion, metaProductId)
        .body(body).retrieve().toBodilessEntity());
  }

  @Override
  public void disconnectFromWaba(String wabaId, String catalogId) {
    requireNonBlank(wabaId, "wabaId");
    requireNonBlank(catalogId, "catalogId");
    call(() -> client.delete().uri("/{version}/{wabaId}/product_catalogs?catalog_id={catalogId}",
        apiVersion, wabaId, catalogId).retrieve().toBodilessEntity());
  }

  @Override
  public List<String> listWabaCatalogIds(String wabaId) {
    requireNonBlank(wabaId, "wabaId");
    GraphIdList r = call(() -> client.get()
        .uri("/{version}/{wabaId}/product_catalogs?fields=id&limit=100", apiVersion, wabaId)
        .retrieve().body(GraphIdList.class));
    if (r == null || r.data == null) return List.of();
    return r.data.stream().map(GraphIdResponse::id).filter(Objects::nonNull).toList();
  }

  /** Only non-null spec fields are sent, so the same builder serves create (all set) and partial
   *  update. Price is minor units + separate currency on the products API, unlike the feed's
   *  "9.00 EUR" string. */
  private static Map<String, Object> productBody(ProductSpec s) {
    Map<String, Object> b = new LinkedHashMap<>();
    if (s.retailerId() != null) b.put("retailer_id", s.retailerId());
    if (s.name() != null) b.put("name", s.name());
    if (s.description() != null) b.put("description", s.description());
    if (s.amountMinor() != null) b.put("price", s.amountMinor());
    if (s.currency() != null) b.put("currency", s.currency());
    if (s.available() != null) b.put("availability", s.available() ? "in stock" : "out of stock");
    if (s.inventory() != null) b.put("inventory", s.inventory());
    if (s.imageUrl() != null) b.put("image_url", s.imageUrl());
    if (s.url() != null) b.put("url", s.url());
    if (s.category() != null) b.put("product_type", s.category());
    return b;
  }

  /** Wraps a Graph call so an HTTP error body becomes a {@link MetaCatalogException} carrying
   *  Meta's own message and code. */
  private static <T> T call(Supplier<T> action) {
    try {
      return action.get();
    } catch (RestClientResponseException ex) {
      String message = ex.getMessage();
      String code = null;
      try {
        GraphErrorEnvelope env = new com.fasterxml.jackson.databind.ObjectMapper()
            .readValue(ex.getResponseBodyAsString(), GraphErrorEnvelope.class);
        if (env != null && env.error != null) {
          if (env.error.message != null) message = env.error.message;
          if (env.error.code != null) code = String.valueOf(env.error.code);
        }
      } catch (Exception ignored) {
        // not a Graph error body
      }
      throw new MetaCatalogException(message, code);
    } catch (RestClientException ex) {
      throw new MetaCatalogException(ex.getMessage(), null);
    }
  }

  private static String enc(String s) {
    return UriUtils.encodePathSegment(s, StandardCharsets.UTF_8);
  }

  /** Strips the {@code https://graph.facebook.com} prefix when Meta's pagination URL is absolute,
   *  so the relative-URL-only {@link RestClient} accepts it. */
  private static String stripGraphHost(String url) {
    int schemeIdx = url.indexOf("://");
    if (schemeIdx < 0) return url;
    int pathIdx = url.indexOf('/', schemeIdx + 3);
    return pathIdx < 0 ? "/" : url.substring(pathIdx);
  }

  /** Meta returns the price as a formatted string ("12.00 USD" or sometimes raw cents). We
   *  extract the leading numeric part, treat a decimal point/comma as major-units, and multiply
   *  by 100 to get minor-units. Currency comes from the separate {@code currency} field when
   *  present, otherwise parsed from the price string. Returns null when the product is unusable.
   *  {@code available} defaults to true unless Meta reports "out of stock"/"discontinued". */
  private static CatalogProduct toCatalogProduct(GraphProduct gp) {
    if (gp == null || gp.retailer_id == null || gp.retailer_id.isBlank()) return null;
    if (gp.name == null || gp.name.isBlank()) return null;
    if (gp.price == null || gp.price.isBlank()) return null;

    Matcher m = PRICE_PATTERN.matcher(gp.price.trim());
    if (!m.find()) return null;
    String numeric = m.group(1);
    String parsedCurrency = m.group(2);
    long amountMinor;
    try {
      if (numeric.contains(".") || numeric.contains(",")) {
        double major = Double.parseDouble(numeric.replace(",", "."));
        amountMinor = Math.round(major * 100.0);
      } else {
        // No decimal point — Meta is returning raw minor units (rare but possible).
        amountMinor = Long.parseLong(numeric);
      }
    } catch (NumberFormatException ex) {
      return null;
    }
    if (amountMinor < 0) return null;

    String currency = gp.currency != null && gp.currency.length() == 3
        ? gp.currency.toUpperCase()
        : (parsedCurrency != null ? parsedCurrency.toUpperCase() : null);
    if (currency == null) return null;

    boolean available = gp.availability == null
        || !(gp.availability.equalsIgnoreCase("out of stock")
            || gp.availability.equalsIgnoreCase("discontinued"));

    return new CatalogProduct(
        gp.id,
        gp.retailer_id.trim(),
        gp.name.trim(),
        gp.description == null ? null : gp.description.trim(),
        currency,
        amountMinor,
        gp.image_url,
        available,
        gp.inventory,
        gp.product_type);
  }

  /** Matches "12.00 USD" / "12,00 EUR" / "1200" / "$12.00" — captures (number, optional 3-letter
   *  currency). Used as a forgiving parser for Meta's price string format. */
  private static final Pattern PRICE_PATTERN =
      Pattern.compile("(\\d+[\\.,]?\\d*)(?:\\s*([A-Z]{3}))?", Pattern.CASE_INSENSITIVE);

  private static String extractId(GraphIdResponse response, String resource) {
    if (response == null || response.id == null || response.id.isBlank()) {
      throw new IllegalStateException("Meta " + resource + " response missing id");
    }
    return response.id;
  }

  private static void requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
  }

  // ── Wire-format records (snake_case to match Graph API verbatim) ──────────

  record GraphIdResponse(String id) {}

  record GraphIdList(List<GraphIdResponse> data) {}

  record GraphCatalog(String id, String name, GraphIdResponse business) {}

  record GraphProduct(
      String id,
      String name,
      String retailer_id,
      String description,
      String price,
      String currency,
      String availability,
      Integer inventory,
      String image_url,
      String product_type) {}

  /** Paged products response — Meta includes a {@code paging.next} URL when more results
   *  remain. */
  record GraphProductPage(List<GraphProduct> data, GraphPaging paging) {}

  record GraphPaging(GraphCursors cursors, String next, String previous) {}

  record GraphCursors(String before, String after) {}

  record GraphErrorEnvelope(GraphError error) {}

  record GraphError(String message, Integer code) {}
}
