package com.expressai.persistence.crypto;

import com.expressai.application.port.out.SecretCipher;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM implementation of {@link SecretCipher}. The key comes from
 * {@code expressai.security.secret-key} (a base64-encoded 32-byte key). Each ciphertext embeds its
 * own random 12-byte IV, so the same plaintext encrypts to different values each time.
 *
 * <p>Output format: {@code v1:} + base64(IV ‖ ciphertext‖tag). The {@code v1:} prefix lets us
 * distinguish encrypted values from legacy plaintext and rotate the scheme later.
 */
@Component
@org.springframework.context.annotation.Primary
public class AesGcmSecretCipher implements SecretCipher {

  private static final String PREFIX = "v1:";
  private static final String TRANSFORMATION = "AES/GCM/NoPadding";
  private static final int IV_LENGTH = 12;
  private static final int TAG_LENGTH_BITS = 128;

  private final SecretKeySpec key;
  private final SecureRandom random = new SecureRandom();

  public AesGcmSecretCipher(@Value("${expressai.security.secret-key}") String base64Key) {
    byte[] keyBytes = Base64.getDecoder().decode(base64Key.trim());
    if (keyBytes.length != 32) {
      throw new IllegalStateException(
          "expressai.security.secret-key must decode to 32 bytes (got " + keyBytes.length + ")");
    }
    this.key = new SecretKeySpec(keyBytes, "AES");
  }

  @Override
  public String encrypt(String plaintext) {
    if (plaintext == null) {
      throw new IllegalArgumentException("plaintext must not be null");
    }
    try {
      byte[] iv = new byte[IV_LENGTH];
      random.nextBytes(iv);
      Cipher cipher = Cipher.getInstance(TRANSFORMATION);
      cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
      byte[] ct = cipher.doFinal(plaintext.getBytes(java.nio.charset.StandardCharsets.UTF_8));
      byte[] combined = ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array();
      return PREFIX + Base64.getEncoder().encodeToString(combined);
    } catch (Exception e) {
      throw new IllegalStateException("failed to encrypt secret", e);
    }
  }

  @Override
  public String decrypt(String ciphertext) {
    if (ciphertext == null || !ciphertext.startsWith(PREFIX)) {
      throw new IllegalArgumentException("value was not produced by this cipher");
    }
    try {
      byte[] combined = Base64.getDecoder().decode(ciphertext.substring(PREFIX.length()));
      byte[] iv = new byte[IV_LENGTH];
      byte[] ct = new byte[combined.length - IV_LENGTH];
      ByteBuffer.wrap(combined).get(iv).get(ct);
      Cipher cipher = Cipher.getInstance(TRANSFORMATION);
      cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
      return new String(cipher.doFinal(ct), java.nio.charset.StandardCharsets.UTF_8);
    } catch (Exception e) {
      throw new IllegalStateException("failed to decrypt secret", e);
    }
  }
}
