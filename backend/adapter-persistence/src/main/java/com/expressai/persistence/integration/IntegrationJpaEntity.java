package com.expressai.persistence.integration;

import com.expressai.domain.enums.IntegrationType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.HashMap;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "integrations")
public class IntegrationJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Enumerated(EnumType.STRING)
  @Column(name = "type", nullable = false)
  private IntegrationType type;

  @Column(name = "enabled", nullable = false)
  private boolean enabled;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "config", columnDefinition = "jsonb")
  private Map<String, Object> config;

  /** Calendar picker (V112): the GOOGLE_CALENDAR calendar this bot reads and writes; NULL =
   *  the account's primary calendar. calendar_name is the owner-facing snapshot of its name. */
  @Column(name = "calendar_id")
  private String calendarId;

  @Column(name = "calendar_name")
  private String calendarName;

  protected IntegrationJpaEntity() {}

  public IntegrationJpaEntity(String id, String botId, IntegrationType type) {
    this.id = id;
    this.botId = botId;
    this.type = type;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public IntegrationType getType() { return type; }
  public boolean isEnabled() { return enabled; }
  public Map<String, Object> getConfig() { return config; }
  public String getCalendarId() { return calendarId; }
  public String getCalendarName() { return calendarName; }

  public void setEnabled(boolean enabled) { this.enabled = enabled; }
  public void setConfig(Map<String, Object> config) {
    this.config = (config == null) ? null : new HashMap<>(config);
  }
  public void setCalendarId(String calendarId) { this.calendarId = calendarId; }
  public void setCalendarName(String calendarName) { this.calendarName = calendarName; }
}
