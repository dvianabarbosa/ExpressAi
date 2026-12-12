package com.expressai.application.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RetailerIdsTest {
  @Test
  void slugFoldsAccentsLowercasesAndTrims() {
    assertThat(RetailerIds.slug("Lentejas com Arroz — opción vegana")).isEqualTo("lentejas-com-arroz-opcion-vegana");
    assertThat(RetailerIds.slug("  ¡Feijoada!!  ")).isEqualTo("feijoada");
    assertThat(RetailerIds.slug("x".repeat(60))).hasSize(40);
    assertThat(RetailerIds.slug("···")).isEqualTo("item");
  }

  @Test
  void generateAppendsTheSuffix() {
    assertThat(RetailerIds.generate("Lentejas", "7f3a")).isEqualTo("lentejas-7f3a");
  }
}
