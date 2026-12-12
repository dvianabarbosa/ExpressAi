package com.expressai.persistence.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "users")
public class UserJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "email", nullable = false, unique = true, length = 191)
  private String email;

  @Column(name = "name")
  private String name;

  @Column(name = "password_hash", length = 191)
  private String passwordHash;

  @Column(name = "email_verified_at")
  private Instant emailVerifiedAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Column(name = "plan", nullable = false, length = 16)
  private String plan;

  protected UserJpaEntity() {}

  public UserJpaEntity(
      String id,
      String email,
      String name,
      String passwordHash,
      Instant emailVerifiedAt,
      Instant createdAt,
      Instant updatedAt,
      String plan) {
    this.id = id;
    this.email = email;
    this.name = name;
    this.passwordHash = passwordHash;
    this.emailVerifiedAt = emailVerifiedAt;
    this.createdAt = createdAt;
    this.updatedAt = updatedAt;
    this.plan = plan;
  }

  public String getId() { return id; }
  public String getEmail() { return email; }
  public String getName() { return name; }
  public String getPasswordHash() { return passwordHash; }
  public Instant getEmailVerifiedAt() { return emailVerifiedAt; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getUpdatedAt() { return updatedAt; }
  public String getPlan() { return plan; }

  public void setEmail(String email) { this.email = email; }
  public void setName(String name) { this.name = name; }
  public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
  public void setEmailVerifiedAt(Instant emailVerifiedAt) { this.emailVerifiedAt = emailVerifiedAt; }
  public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
  public void setPlan(String plan) { this.plan = plan; }
}
