package com.expressai.persistence;

import com.expressai.application.port.out.SecretCipher;
import com.expressai.persistence.crypto.AesGcmSecretCipher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** Minimal Spring Boot configuration root used only by {@code @DataJpaTest} slice tests in
 *  this module. The real application bootstrap lives in the future {@code app-bootstrap}
 *  module. */
@SpringBootApplication
public class PersistenceTestApplication {

  @Bean
  public SecretCipher secretCipher(
      @Value("${expressai.security.secret-key:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=}") String key) {
    return new AesGcmSecretCipher(key);
  }
}
