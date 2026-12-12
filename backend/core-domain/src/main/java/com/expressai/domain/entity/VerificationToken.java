package com.expressai.domain.entity;

import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.Objects;

/** Single-use email verification or password-reset token. Mirrors the NextAuth model. */
public final class VerificationToken {

  private final Email identifier;
  private final String token;
  private final Instant expiresAt;

  private VerificationToken(Email identifier, String token, Instant expiresAt) {
    this.identifier = Objects.requireNonNull(identifier, "identifier");
    if (token == null || token.isBlank()) {
      throw new IllegalArgumentException("token must not be blank");
    }
    this.token = token;
    this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
  }

  public static VerificationToken issue(Email identifier, String token, Instant expiresAt) {
    return new VerificationToken(identifier, token, expiresAt);
  }

  public boolean isExpiredAt(Instant now) {
    return !expiresAt.isAfter(now);
  }

  public boolean matches(Email candidateIdentifier, String candidateToken) {
    return identifier.equals(candidateIdentifier) && token.equals(candidateToken);
  }

  public Email identifier() { return identifier; }
  public String token() { return token; }
  public Instant expiresAt() { return expiresAt; }
}
