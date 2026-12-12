package com.expressai.application.port.out;

import com.expressai.domain.id.MetaCatalogId;
import java.util.List;

/**
 * Outbound port for Meta's Commerce Catalog API
 * (https://developers.facebook.com/docs/marketing-api/catalog/guides/catalog).
 *
 * <p>The gateway is the only place that knows the Graph API endpoints, version, or auth scheme.
 * Meta IS the product catalog's source of truth: the dashboard reads and writes products through
 * this port directly, rather than mirroring them into our own database. It models catalog
 * lookup, full product CRUD, inventory/availability flips, and connecting a catalog to a WABA so
 * customers can browse it on WhatsApp.
 */
public interface MetaCatalogGateway {

  /** Creates a new catalog under the given Meta business asset.
   *  Maps to {@code POST /{business_id}/owned_product_catalogs}. */
  MetaCatalogId createCatalog(String businessId, String name);

  /** Looks up a catalog's own name and owning business id. Maps to
   *  {@code GET /{catalog_id}?fields=id,name,business}. */
  CatalogInfo getCatalog(String catalogId);

  /** Paginates the full product list of a catalog with every field the dashboard needs to
   *  render and edit products. Maps to {@code GET /{catalog_id}/products} with fields
   *  {@code id,retailer_id,name,description,price,currency,availability,inventory,image_url,
   *  product_type}. Implementations should follow Meta's cursor pagination until exhausted and
   *  skip items missing required fields silently so one bad row doesn't kill the read. */
  List<CatalogProduct> listProducts(String catalogId);

  /** Creates a new product in the given catalog. Maps to {@code POST /{catalog_id}/products}.
   *  Returns Meta's own product id (not the retailer id). */
  String createProduct(String catalogId, ProductSpec spec);

  /** Updates an existing product in place. Maps to {@code POST /{meta_product_id}} with only the
   *  non-null fields of {@code spec} in the body — null fields are left untouched on Meta's
   *  side. */
  void updateProduct(String metaProductId, ProductSpec spec);

  /** Deletes a product from its catalog. Maps to {@code DELETE /{meta_product_id}}. */
  void deleteProduct(String metaProductId);

  /** Flips a single product's stock count and {@code availability} together. Maps to
   *  {@code POST /{meta_product_id}} with {@code inventory} and {@code availability}. Used by
   *  the stock flow: when a sale drops inventory to 0, push {@code available=false} so the
   *  WhatsApp shop hides the item; when restocked, push {@code available=true}. */
  void setInventory(String metaProductId, int inventory, boolean available);


  /** Disconnects a catalog from a WABA. Maps to
   *  {@code DELETE /{waba_id}/product_catalogs?catalog_id=...}. */
  void disconnectFromWaba(String wabaId, String catalogId);

  /** Lists the catalog ids currently connected to a WABA. Maps to
   *  {@code GET /{waba_id}/product_catalogs?fields=id}. */
  List<String> listWabaCatalogIds(String wabaId);

  /** A catalog's own identity: Meta's id, its display name, and the Meta business asset that
   *  owns it. */
  record CatalogInfo(String id, String name, String businessId) {}

  /** A full Meta catalog product, as read for the dashboard's product list/edit UI.
   *  {@link #amountMinor} is the unit price already converted to the smallest currency unit
   *  (cents for EUR/USD); Meta's price field comes formatted, and the gateway does the parsing
   *  so callers stay clean. {@link #inventory} and {@link #category} are null when Meta didn't
   *  return them (untracked stock / no product_type set). */
  record CatalogProduct(
      String metaProductId,
      String retailerId,
      String name,
      String description,
      String currency,
      long amountMinor,
      String imageUrl,
      boolean available,
      Integer inventory,
      String category) {}

  /** The fields of a product create/update call. Every field is nullable: on create, callers
   *  are expected to fill in what they have; on update, a null field means "leave this field
   *  untouched on Meta's side" rather than "clear it". */
  record ProductSpec(
      String retailerId,
      String name,
      String description,
      Long amountMinor,
      String currency,
      Boolean available,
      Integer inventory,
      String imageUrl,
      String url,
      String category) {}
}
