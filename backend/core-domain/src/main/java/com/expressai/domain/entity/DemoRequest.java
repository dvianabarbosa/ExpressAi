package com.expressai.domain.entity;

import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** Lead-capture form submission from the marketing site. */
public final class DemoRequest {

  private final String id;
  private final String name;
  private final Email email;
  private final String message;
  private final Instant createdAt;

  private DemoRequest(String id, String name, Email email, String message, Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id");
    if (name == null || name.isBlank()) {
      throw new IllegalArgumentException("name must not be blank");
    }
    this.name = name;
    this.email = Objects.requireNonNull(email, "email");
    this.message = (message == null || message.isBlank()) ? null : message;
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
  }

  public static DemoRequest submit(String id, String name, Email email, String message, Instant now) {
    return new DemoRequest(id, name, email, message, now);
  }

  public String id() { return id; }
  public String name() { return name; }
  public Email email() { return email; }
  public Optional<String> message() { return Optional.ofNullable(message); }
  public Instant createdAt() { return createdAt; }
}
