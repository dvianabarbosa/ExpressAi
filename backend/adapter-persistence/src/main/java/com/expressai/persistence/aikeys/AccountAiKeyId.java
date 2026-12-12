package com.expressai.persistence.aikeys;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/** Composite key for {@link AccountAiKeyJpaEntity}: an account and an AI provider. */
@Embeddable
public class AccountAiKeyId implements Serializable {

  @Column(name = "user_id", nullable = false, updatable = false)
  private String userId;

  @Column(name = "provider", nullable = false, updatable = false, length = 16)
  private String provider;

  protected AccountAiKeyId() {}

  public AccountAiKeyId(String userId, String provider) {
    this.userId = userId;
    this.provider = provider;
  }

  public String getUserId() {
    return userId;
  }

  public String getProvider() {
    return provider;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof AccountAiKeyId that)) {
      return false;
    }
    return Objects.equals(userId, that.userId) && Objects.equals(provider, that.provider);
  }

  @Override
  public int hashCode() {
    return Objects.hash(userId, provider);
  }
}
