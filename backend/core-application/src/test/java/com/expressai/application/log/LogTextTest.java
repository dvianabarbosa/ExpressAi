package com.expressai.application.log;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LogTextTest {

  @Test
  void nullReturnsNull() {
    assertThat(LogText.bounded(null)).isNull();
  }

  @Test
  void shortStringReturnsUnchanged() {
    assertThat(LogText.bounded("hello world")).isEqualTo("hello world");
  }

  @Test
  void exactLengthReturnsUnchanged() {
    String text = "a".repeat(300);
    assertThat(LogText.bounded(text)).isEqualTo(text);
  }

  @Test
  void longStringIsTruncatedWithExcessCount() {
    String text = "a".repeat(350);
    String result = LogText.bounded(text);
    assertThat(result).isEqualTo("a".repeat(300) + "…(+50)");
  }

  @Test
  void customMaxCharsIsRespected() {
    assertThat(LogText.bounded("abcdefghij", 5)).isEqualTo("abcde…(+5)");
  }
}
