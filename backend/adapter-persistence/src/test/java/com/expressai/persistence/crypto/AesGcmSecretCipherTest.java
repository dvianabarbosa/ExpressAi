package com.expressai.persistence.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AesGcmSecretCipherTest {

  // All-zero 32-byte key (base64), matching the test/dev default.
  private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

  private final AesGcmSecretCipher cipher = new AesGcmSecretCipher(KEY);

  @Test
  void roundTripsPlaintext() {
    String secret = "hunter2-éü-password";

    String encrypted = cipher.encrypt(secret);

    assertThat(encrypted).startsWith("v1:").doesNotContain(secret);
    assertThat(cipher.decrypt(encrypted)).isEqualTo(secret);
  }

  @Test
  void sameInputEncryptsToDifferentCiphertexts() {
    assertThat(cipher.encrypt("abc")).isNotEqualTo(cipher.encrypt("abc"));
  }

  @Test
  void decryptRejectsNonCipherValue() {
    assertThatThrownBy(() -> cipher.decrypt("plaintext"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void decryptRejectsTamperedCiphertext() {
    String encrypted = cipher.encrypt("secret");
    String tampered = encrypted.substring(0, encrypted.length() - 2)
        + (encrypted.endsWith("A=") ? "B=" : "A=");

    assertThatThrownBy(() -> cipher.decrypt(tampered))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void constructorRejectsWrongLengthKey() {
    assertThatThrownBy(() -> new AesGcmSecretCipher("dG9vc2hvcnQ="))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void readStoredDecryptsCiphertext() {
    String secret = "secret-token-123";
    String encrypted = cipher.encrypt(secret);

    assertThat(cipher.readStored(encrypted)).isEqualTo(secret);
  }

  @Test
  void readStoredReturnsLegacyPlainValuesUnchanged() {
    assertThat(cipher.readStored("IGQWRNcGV4WV...")).isEqualTo("IGQWRNcGV4WV...");
    assertThat(cipher.readStored("ya29.a0AfH6SM...")).isEqualTo("ya29.a0AfH6SM...");
    assertThat(cipher.readStored("1//04abc-refresh...")).isEqualTo("1//04abc-refresh...");
  }

  @Test
  void readStoredHandlesNullAndBlank() {
    assertThat(cipher.readStored(null)).isNull();
    assertThat(cipher.readStored("")).isEqualTo("");
    assertThat(cipher.readStored("   ")).isEqualTo("   ");
  }
}
