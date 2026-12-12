package com.expressai.application.port.out;

/**
 * Symmetric encryption for credentials that must be stored recoverable (not hashed) — e.g. an SMTP
 * account password, Instagram access token, Google OAuth access/refresh tokens or
 * webhook signing secrets. Every credential stored to act for a customer uses this.
 */
public interface SecretCipher {

  /** Encrypts {@code plaintext}, returning an opaque, self-describing string safe to persist. */
  String encrypt(String plaintext);

  /** Reverses {@link #encrypt}. Throws if the input was not produced by this cipher. */
  String decrypt(String ciphertext);

  /**
   * Decrypts {@code value} if it starts with {@code v1:}, and returns any other value unchanged
   * (supporting legacy unencrypted values, null, and blank strings).
   */
  default String readStored(String value) {
    if (value == null || value.isBlank()) {
      return value;
    }
    if (value.startsWith("v1:")) {
      return decrypt(value);
    }
    return value;
  }
}
