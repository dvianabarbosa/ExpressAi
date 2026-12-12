package com.expressai.application.port.out;

/** Cryptographically secure opaque token generator (verification, password reset). */
public interface TokenGenerator {

  /** Returns a hex/base64 string of at least 32 random bytes of entropy. */
  String generate();
}
