package com.expressai.application.i18n;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.i18n.MarketingOptOutKeywords.Intent;
import org.junit.jupiter.api.Test;

class MarketingOptOutKeywordsTest {

  @Test
  void detectsOptOutInBothLanguagesIgnoringCasePunctuationAccents() {
    assertThat(MarketingOptOutKeywords.classify("STOP")).isEqualTo(Intent.OPT_OUT);
    assertThat(MarketingOptOutKeywords.classify(" stop. ")).isEqualTo(Intent.OPT_OUT);
    assertThat(MarketingOptOutKeywords.classify("Baja")).isEqualTo(Intent.OPT_OUT);
    assertThat(MarketingOptOutKeywords.classify("¡BASTA!")).isEqualTo(Intent.OPT_OUT);
    assertThat(MarketingOptOutKeywords.classify("darme de baja")).isEqualTo(Intent.OPT_OUT);
    assertThat(MarketingOptOutKeywords.classify("unsubscribe")).isEqualTo(Intent.OPT_OUT);
  }

  @Test
  void detectsOptIn() {
    assertThat(MarketingOptOutKeywords.classify("START")).isEqualTo(Intent.OPT_IN);
    assertThat(MarketingOptOutKeywords.classify("alta")).isEqualTo(Intent.OPT_IN);
  }

  @Test
  void recognisesUnsubscribeButtonLabelsByContains() {
    assertThat(MarketingOptOutKeywords.isUnsubscribeButtonLabel("Unsubscribe")).isTrue();
    assertThat(MarketingOptOutKeywords.isUnsubscribeButtonLabel("Cancelar suscripción")).isTrue();
    assertThat(MarketingOptOutKeywords.isUnsubscribeButtonLabel("🚫 No recibir más")).isTrue();
    assertThat(MarketingOptOutKeywords.isUnsubscribeButtonLabel("Darse de baja")).isTrue();
    assertThat(MarketingOptOutKeywords.isUnsubscribeButtonLabel("Ver menú")).isFalse();
    assertThat(MarketingOptOutKeywords.isUnsubscribeButtonLabel("")).isFalse();
  }

  @Test
  void ordinarySentencesAreNotOptOut() {
    assertThat(MarketingOptOutKeywords.classify("please stop sending so much salt"))
        .isEqualTo(Intent.NONE);
    assertThat(MarketingOptOutKeywords.classify("when does it start?")).isEqualTo(Intent.NONE);
    assertThat(MarketingOptOutKeywords.classify("hola, quiero pedir 2 raciones")).isEqualTo(Intent.NONE);
    assertThat(MarketingOptOutKeywords.classify("")).isEqualTo(Intent.NONE);
    assertThat(MarketingOptOutKeywords.classify(null)).isEqualTo(Intent.NONE);
  }
}
