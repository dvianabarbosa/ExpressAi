package com.expressai.application.port.out;

/** Hashing + verification of user passwords (bcrypt or equivalent). */
public interface PasswordHasher {

  String hash(String plaintext);

  boolean matches(String plaintext, String hash);
}
