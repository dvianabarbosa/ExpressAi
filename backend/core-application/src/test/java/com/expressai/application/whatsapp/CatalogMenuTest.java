package com.expressai.application.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.application.port.out.WhatsappGateway.ProductListSection;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CatalogMenuTest {

  private static CatalogProduct p(String sku, String category, boolean available) {
    return new CatalogProduct("m-" + sku, sku, "Name " + sku, null, "EUR", 100L, null, available, null, category);
  }

  @Test
  void groupsByCategoryInFirstAppearanceOrderWithUncategorisedLast() {
    List<CatalogProduct> products = List.of(
        p("a", "Lunes", true), p("b", null, true), p("c", "Martes", true), p("d", "Lunes", true));

    CatalogMenu menu = CatalogMenu.fromProducts("cat", "Menú", products, "es");

    List<ProductListSection> sections = menu.menuMessage().sections();
    assertThat(sections).extracting(ProductListSection::title).containsExactly("Lunes", "Martes", "Productos");
    assertThat(sections.get(0).productRetailerIds()).containsExactly("a", "d");
    assertThat(sections.get(2).productRetailerIds()).containsExactly("b");
  }

  @Test
  void hidesOutOfStockProductsAndDisablesWhenNothingIsLeft() {
    assertThat(CatalogMenu.fromProducts("cat", "Menú", List.of(p("a", null, true), p("b", null, false)), "es")
        .menuMessage().sections().get(0).productRetailerIds()).containsExactly("a");
    assertThat(CatalogMenu.fromProducts("cat", "Menú", List.of(p("b", null, false)), "es").isEnabled()).isFalse();
  }

  @Test
  void splitsACategoryOverThirtyItemsAndCapsAtTenSections() {
    List<CatalogProduct> products = new ArrayList<>();
    for (int i = 0; i < 35; i++) products.add(p("big-" + i, "Big", true));
    for (int c = 0; c < 12; c++) products.add(p("c" + c, "Cat" + c, true));

    List<ProductListSection> sections = CatalogMenu.fromProducts("cat", "Menú", products, "en").menuMessage().sections();

    assertThat(sections).hasSize(10);
    assertThat(sections.get(0).title()).isEqualTo("Big 1");
    assertThat(sections.get(0).productRetailerIds()).hasSize(30);
    assertThat(sections.get(1).title()).isEqualTo("Big 2");
    assertThat(sections.get(1).productRetailerIds()).hasSize(5);
  }

  @Test
  void sectionTitlesAreTrimmedToWhatsappLimit() {
    List<ProductListSection> sections = CatalogMenu.fromProducts("cat", "Menú",
        List.of(p("a", "Una categoría con un nombre larguísimo", true)), "es").menuMessage().sections();
    assertThat(sections.get(0).title().length()).isLessThanOrEqualTo(24);
  }
}
