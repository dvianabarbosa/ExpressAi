package com.expressai.persistence.voicecall;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "voice_calls")
public class VoiceCallJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "external_call_id", nullable = false, unique = true)
  private String externalCallId;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "conversation_id", nullable = false)
  private String conversationId;

  @Column(name = "direction", nullable = false, length = 16)
  private String direction;

  @Column(name = "outcome", nullable = false, length = 24)
  private String outcome;

  @Column(name = "started_at", nullable = false)
  private Instant startedAt;

  @Column(name = "ended_at")
  private Instant endedAt;

  @Column(name = "duration_seconds", nullable = false)
  private int durationSeconds;

  @Column(name = "transcript", columnDefinition = "text")
  private String transcript;

  @Column(name = "summary", columnDefinition = "text")
  private String summary;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "paid_by", nullable = false, length = 16)
  private String paidBy = "PLATFORM";

  protected VoiceCallJpaEntity() {}

  public VoiceCallJpaEntity(
      String id,
      String externalCallId,
      String botId,
      String conversationId,
      String direction,
      String outcome,
      Instant startedAt,
      Instant endedAt,
      int durationSeconds,
      String transcript,
      String summary,
      Instant createdAt,
      String paidBy) {
    this.id = id;
    this.externalCallId = externalCallId;
    this.botId = botId;
    this.conversationId = conversationId;
    this.direction = direction;
    this.outcome = outcome;
    this.startedAt = startedAt;
    this.endedAt = endedAt;
    this.durationSeconds = durationSeconds;
    this.transcript = transcript;
    this.summary = summary;
    this.createdAt = createdAt;
    this.paidBy = paidBy;
  }

  public String getId() { return id; }
  public String getExternalCallId() { return externalCallId; }
  public String getBotId() { return botId; }
  public String getConversationId() { return conversationId; }
  public String getDirection() { return direction; }
  public String getOutcome() { return outcome; }
  public Instant getStartedAt() { return startedAt; }
  public Instant getEndedAt() { return endedAt; }
  public int getDurationSeconds() { return durationSeconds; }
  public String getTranscript() { return transcript; }
  public String getSummary() { return summary; }
  public Instant getCreatedAt() { return createdAt; }
  public String getPaidBy() { return paidBy; }
}
