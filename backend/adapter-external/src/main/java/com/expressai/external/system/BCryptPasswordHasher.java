package com.expressai.external.system;

import com.expressai.application.port.out.PasswordHasher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class BCryptPasswordHasher implements PasswordHasher {

  private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

  @Override
  public String hash(String plaintext) {
    return encoder.encode(plaintext);
  }

  @Override
  public boolean matches(String plaintext, String hash) {
    return encoder.matches(plaintext, hash);
  }
}
