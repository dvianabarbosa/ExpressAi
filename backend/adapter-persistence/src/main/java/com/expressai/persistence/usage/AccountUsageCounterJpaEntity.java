package com.expressai.persistence.usage;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "account_usage_counters")
public class AccountUsageCounterJpaEntity {

  @EmbeddedId private AccountUsageId id;

  @Column(name = "messages_used", nullable = false)
  private int messagesUsed;

  protected AccountUsageCounterJpaEntity() {}

  public AccountUsageCounterJpaEntity(AccountUsageId id, int messagesUsed) {
    this.id = id;
    this.messagesUsed = messagesUsed;
  }

  public AccountUsageId getId() {
    return id;
  }

  public int getMessagesUsed() {
    return messagesUsed;
  }
}
