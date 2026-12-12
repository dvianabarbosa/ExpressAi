package com.expressai.persistence.verification;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "verification_tokens")
public class VerificationTokenJpaEntity {

  @EmbeddedId
  private Pk pk;

  @Column(name = "expires", nullable = false)
  private Instant expires;

  protected VerificationTokenJpaEntity() {}

  public VerificationTokenJpaEntity(String identifier, String token, Instant expires) {
    this.pk = new Pk(identifier, token);
    this.expires = expires;
  }

  public Pk getPk() { return pk; }
  public Instant getExpires() { return expires; }

  @Embeddable
  public static class Pk implements Serializable {

    @Column(name = "identifier", nullable = false, length = 191)
    private String identifier;

    @Column(name = "token", nullable = false, length = 191)
    private String token;

    protected Pk() {}

    public Pk(String identifier, String token) {
      this.identifier = identifier;
      this.token = token;
    }

    public String getIdentifier() { return identifier; }
    public String getToken() { return token; }

    @Override
    public boolean equals(Object o) {
      if (this == o) return true;
      if (!(o instanceof Pk other)) return false;
      return Objects.equals(identifier, other.identifier) && Objects.equals(token, other.token);
    }

    @Override
    public int hashCode() {
      return Objects.hash(identifier, token);
    }
  }
}
