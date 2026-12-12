package com.expressai.persistence.contact;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/** Composite key for {@link BotContactJpaEntity}: a bot and an E.164 phone. */
@Embeddable
public class BotContactId implements Serializable {

  @Column(name = "bot_id", nullable = false, updatable = false)
  private String botId;

  @Column(name = "phone", nullable = false, updatable = false, length = 16)
  private String phone;

  protected BotContactId() {}

  public BotContactId(String botId, String phone) {
    this.botId = botId;
    this.phone = phone;
  }

  public String getBotId() { return botId; }
  public String getPhone() { return phone; }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (!(o instanceof BotContactId that)) return false;
    return Objects.equals(botId, that.botId) && Objects.equals(phone, that.phone);
  }

  @Override
  public int hashCode() {
    return Objects.hash(botId, phone);
  }
}
