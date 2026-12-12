package com.expressai.application.whatsapp;

import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.application.port.out.WhatsappGateway.ProductListMessage;
import com.expressai.application.port.out.WhatsappGateway.ProductListSection;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** WhatsApp catalog "menu" send for a single bot. Built per-request by
 *  {@link CatalogMenuResolver} from the bot's CATALOG asset + the real products Meta returns
 *  for that catalog. No hardcoded sections — every bot's menu reflects whatever products are
 *  live in its own Meta catalog. */
public record CatalogMenu(
    ProductListMessage menuMessage,
    String confirmationText) {

  /** WhatsApp's Multi-Product Message hard limits — Meta rejects payloads over these. */
  private static final int MAX_SECTIONS = 10;
  private static final int MAX_ITEMS_PER_SECTION = 30;

  private static final Pattern MENU_TRIGGER = Pattern.compile("\\b(menu|catalogo|catalog)\\b");

  /** When the customer's message also asks for a reminder ("recuérdame el menú", "remind me
   *  about tomorrow's menu"), do NOT short-circuit to the catalog list — let the message reach
   *  the LLM so it can call set_oneshot_reminder / set_reminder_preferences. Prefix matching
   *  catches typos like "recordatio". */
  private static final Pattern REMINDER_HINT = Pattern.compile(
      "\\b(record\\w*|recuerd\\w*|avis\\w*|remind\\w*|notify\\w*)\\b");

  public CatalogMenu {
    confirmationText = normalizeText(confirmationText);
  }

  public static CatalogMenu disabled() {
    return new CatalogMenu(null, "");
  }

  /** Builds a per-bot menu from the real products in the bot's Meta catalog. Products are grouped
   *  into sections by category ({@link CatalogProduct#category()}) — see {@link #groupIntoSections}.
   *  The {@code catalogName} is shown as the message header (truncated to fit WhatsApp's spec);
   *  {@code language} selects Spanish vs English copy for the surrounding text. */
  public static CatalogMenu fromProducts(
      String catalogId,
      String catalogName,
      List<CatalogProduct> products,
      String language) {
    if (catalogId == null || catalogId.isBlank() || products == null || products.isEmpty()) {
      return disabled();
    }

    boolean english = "en".equals(language);
    String header = trimToLength(
        (catalogName == null || catalogName.isBlank())
            ? (english ? "Catalog" : "Catálogo")
            : catalogName,
        60);
    String body = english
        ? "Pick what you'd like and we'll confirm your order."
        : "Elige lo que quieras y confirmamos tu pedido.";
    String footer = english ? "" : "";

    List<ProductListSection> sections = groupIntoSections(products, english);
    if (sections.isEmpty()) return disabled();

    return new CatalogMenu(
        new ProductListMessage(catalogId.trim(), header, body, footer, sections),
        english ? "I'll send you the catalog." : "Te envío el catálogo.");
  }

  public boolean isEnabled() {
    return menuMessage != null
        && menuMessage.catalogId() != null
        && !menuMessage.catalogId().isBlank()
        && menuMessage.sections() != null
        && !menuMessage.sections().isEmpty();
  }

  public boolean matchesTrigger(String text) {
    if (!isEnabled()) return false;
    String normalized = normalize(text);
    if (REMINDER_HINT.matcher(normalized).find()) return false;
    return MENU_TRIGGER.matcher(normalized).find();
  }

  /** Sections follow the owner's categories (Meta {@code product_type}) in first-appearance order,
   *  uncategorised items last under "Productos"/"Products". Out-of-stock products are hidden — a
   *  tap on one would only produce an order we cannot fulfil. A category over 30 items splits into
   *  "Name 1", "Name 2"; at most 10 sections are sent, WhatsApp's hard cap. */
  private static List<ProductListSection> groupIntoSections(List<CatalogProduct> products, boolean english) {
    String uncategorised = english ? "Products" : "Productos";
    java.util.LinkedHashMap<String, List<String>> byCategory = new java.util.LinkedHashMap<>();
    List<String> noCategory = new ArrayList<>();
    for (CatalogProduct p : products) {
      if (!p.available()) continue;
      String category = p.category() == null ? "" : p.category().trim();
      if (category.isEmpty()) noCategory.add(p.retailerId());
      else byCategory.computeIfAbsent(category, k -> new ArrayList<>()).add(p.retailerId());
    }
    if (!noCategory.isEmpty()) byCategory.put(uncategorised, noCategory);

    List<ProductListSection> out = new ArrayList<>();
    for (var entry : byCategory.entrySet()) {
      List<String> ids = entry.getValue();
      int parts = (ids.size() + MAX_ITEMS_PER_SECTION - 1) / MAX_ITEMS_PER_SECTION;
      for (int s = 0; s < parts && out.size() < MAX_SECTIONS; s++) {
        int from = s * MAX_ITEMS_PER_SECTION;
        int to = Math.min(ids.size(), from + MAX_ITEMS_PER_SECTION);
        String title = parts == 1 ? entry.getKey() : entry.getKey() + " " + (s + 1);
        out.add(new ProductListSection(trimToLength(title, 24), new ArrayList<>(ids.subList(from, to))));
      }
      if (out.size() >= MAX_SECTIONS) break;
    }
    return out;
  }

  private static String trimToLength(String value, int max) {
    if (value == null) return "";
    String trimmed = value.trim();
    return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
  }

  private static String normalize(String value) {
    if (value == null) return "";
    return Normalizer.normalize(value, Normalizer.Form.NFD)
        .replaceAll("\\p{M}+", "")
        .toLowerCase(Locale.ROOT)
        .trim();
  }

  private static String normalizeText(String value) {
    return value == null ? "" : value.trim();
  }
}
