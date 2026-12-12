package com.expressai.persistence.demorequest;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "demo_requests")
public class DemoRequestJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "name", nullable = false)
  private String name;

  @Column(name = "email", nullable = false, length = 191)
  private String email;

  @Column(name = "message")
  private String message;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected DemoRequestJpaEntity() {}

  public DemoRequestJpaEntity(
      String id, String name, String email, String message, Instant createdAt) {
    this.id = id;
    this.name = name;
    this.email = email;
    this.message = message;
    this.createdAt = createdAt;
  }

  public String getId() { return id; }
  public String getName() { return name; }
  public String getEmail() { return email; }
  public String getMessage() { return message; }
  public Instant getCreatedAt() { return createdAt; }
}
