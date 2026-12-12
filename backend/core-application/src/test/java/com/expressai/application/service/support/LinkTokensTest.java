package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LinkTokensTest {

  @Test
  void sha256HexMatchesTheKnownVector() {
    // NIST FIPS 180-2 test vector for "abc".
    assertThat(LinkTokens.sha256Hex("abc"))
        .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
  }
}
