package com.expressai.domain.entity;

import com.expressai.domain.enums.AccountPlan;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * The authenticated end user of the dashboard. Owns one or more {@link Bot}s.
 *
 * <p>Mutable by design — business operations like {@link #verifyEmail(Instant)} and
 * {@link #setPasswordHash(String, Instant)} mutate state and update {@code updatedAt}.
 */
public final class User {

  private final UserId id;
  private final Email email;
  private String name;
  private String passwordHash;
  private Instant emailVerifiedAt;
  private final Instant createdAt;
  private Instant updatedAt;
  private final AccountPlan plan;

  private User(
      UserId id,
      Email email,
      String name,
      String passwordHash,
      Instant emailVerifiedAt,
      Instant createdAt,
      Instant updatedAt,
      AccountPlan plan) {
    this.id = Objects.requireNonNull(id, "id");
    this.email = Objects.requireNonNull(email, "email");
    this.name = name;
    this.passwordHash = passwordHash;
    this.emailVerifiedAt = emailVerifiedAt;
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
    this.plan = Objects.requireNonNull(plan, "plan");
  }

  /** Factory for a fresh signup — unverified, no password yet. */
  public static User newSignup(UserId id, Email email, Instant now) {
    return new User(id, email, null, null, null, now, now, AccountPlan.FREE);
  }

  /** Factory used by repositories to rebuild a persisted user. Defaults to {@link
   *  AccountPlan#FREE} — kept for callers (mostly tests) that predate plans. */
  public static User rehydrate(
      UserId id,
      Email email,
      String name,
      String passwordHash,
      Instant emailVerifiedAt,
      Instant createdAt,
      Instant updatedAt) {
    return rehydrate(
        id, email, name, passwordHash, emailVerifiedAt, createdAt, updatedAt, AccountPlan.FREE);
  }

  /** Factory used by repositories to rebuild a persisted user, carrying its stored plan. */
  public static User rehydrate(
      UserId id,
      Email email,
      String name,
      String passwordHash,
      Instant emailVerifiedAt,
      Instant createdAt,
      Instant updatedAt,
      AccountPlan plan) {
    return new User(id, email, name, passwordHash, emailVerifiedAt, createdAt, updatedAt, plan);
  }

  public void verifyEmail(Instant now) {
    if (emailVerifiedAt != null) {
      return;
    }
    this.emailVerifiedAt = now;
    this.updatedAt = now;
  }

  public void setPasswordHash(String hash, Instant now) {
    if (hash == null || hash.isBlank()) {
      throw new IllegalArgumentException("password hash must not be blank");
    }
    this.passwordHash = hash;
    this.updatedAt = now;
  }

  public boolean hasVerifiedEmail() {
    return emailVerifiedAt != null;
  }

  public boolean hasPassword() {
    return passwordHash != null && !passwordHash.isBlank();
  }

  public UserId id() {
    return id;
  }

  public Email email() {
    return email;
  }

  public Optional<String> name() {
    return Optional.ofNullable(name);
  }

  public Optional<String> passwordHash() {
    return Optional.ofNullable(passwordHash);
  }

  public Optional<Instant> emailVerifiedAt() {
    return Optional.ofNullable(emailVerifiedAt);
  }

  public Instant createdAt() {
    return createdAt;
  }

  public Instant updatedAt() {
    return updatedAt;
  }

  public AccountPlan plan() {
    return plan;
  }
}
