package com.expressai.application.spend;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SpendAttributionTest {

  @Test
  void scopesNestAndRestore() {
    assertThat(SpendAttribution.currentBotId()).isEmpty();
    try (var outer = SpendAttribution.forBot("bot-a")) {
      assertThat(SpendAttribution.currentBotId()).hasValue("bot-a");
      try (var inner = SpendAttribution.forBot("bot-b")) {
        assertThat(SpendAttribution.currentBotId()).hasValue("bot-b");
      }
      assertThat(SpendAttribution.currentBotId()).hasValue("bot-a");
      try (var cleared = SpendAttribution.forBot(null)) {
        assertThat(SpendAttribution.currentBotId()).isEmpty();
      }
      assertThat(SpendAttribution.currentBotId()).hasValue("bot-a");
    }
    assertThat(SpendAttribution.currentBotId()).isEmpty();
  }

  @Test
  void closingTwiceDoesNotClobberAnOuterScope() {
    try (var outer = SpendAttribution.forBot("bot-a")) {
      var inner = SpendAttribution.forBot("bot-b");
      inner.close();
      try (var other = SpendAttribution.forBot("bot-c")) {
        inner.close();
        assertThat(SpendAttribution.currentBotId()).hasValue("bot-c");
      }
    }
  }
}
