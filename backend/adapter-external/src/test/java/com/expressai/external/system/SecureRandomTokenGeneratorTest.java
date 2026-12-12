package com.expressai.external.system;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.TokenGenerator;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SecureRandomTokenGeneratorTest {

  private final TokenGenerator tokens = new SecureRandomTokenGenerator();

  @Test
  void tokensAreUrlSafeBase64WithoutPadding() {
    String token = tokens.generate();
    assertThat(token).isNotBlank().matches("^[A-Za-z0-9_-]+$");
  }

  @Test
  void tokensCarryAtLeast32BytesOfEntropy() {
    // 32 bytes -> 43 base64url chars without padding.
    assertThat(tokens.generate()).hasSizeGreaterThanOrEqualTo(43);
  }

  @Test
  void successiveTokensAreUnique() {
    Set<String> seen = new HashSet<>();
    for (int i = 0; i < 1000; i++) seen.add(tokens.generate());
    assertThat(seen).hasSize(1000);
  }
}
