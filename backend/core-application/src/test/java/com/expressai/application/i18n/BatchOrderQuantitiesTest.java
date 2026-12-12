package com.expressai.application.i18n;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BatchOrderQuantitiesTest {

  @Test
  void recognisesOtherAmountButtonLabels() {
    assertThat(BatchOrderQuantities.isOtherAmountButtonLabel("Otra cantidad")).isTrue();
    assertThat(BatchOrderQuantities.isOtherAmountButtonLabel("Other amount")).isTrue();
    assertThat(BatchOrderQuantities.isOtherAmountButtonLabel("🔢 Otra")).isTrue();
    assertThat(BatchOrderQuantities.isOtherAmountButtonLabel("Pedir 2 raciones")).isFalse();
    assertThat(BatchOrderQuantities.isOtherAmountButtonLabel("")).isFalse();
  }

  @Test
  void parsesBareQuantityReplies() {
    assertThat(BatchOrderQuantities.parseQuantity("5")).isEqualTo(5);
    assertThat(BatchOrderQuantities.parseQuantity(" 3 ")).isEqualTo(3);
    assertThat(BatchOrderQuantities.parseQuantity("5 raciones")).isEqualTo(5);
    assertThat(BatchOrderQuantities.parseQuantity("10 platos")).isEqualTo(10);
    assertThat(BatchOrderQuantities.parseQuantity("2 raciÓn")).isEqualTo(2);
  }

  @Test
  void leavesSentencesAndNonQuantitiesToTheLlm() {
    assertThat(BatchOrderQuantities.parseQuantity("quiero unas 5 raciones")).isNull();
    assertThat(BatchOrderQuantities.parseQuantity("hola")).isNull();
    assertThat(BatchOrderQuantities.parseQuantity("0")).isNull();
    assertThat(BatchOrderQuantities.parseQuantity("")).isNull();
    assertThat(BatchOrderQuantities.parseQuantity(null)).isNull();
  }
}
