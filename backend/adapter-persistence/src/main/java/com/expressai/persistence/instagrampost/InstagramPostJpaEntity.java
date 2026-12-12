package com.expressai.persistence.instagrampost;

import com.expressai.persistence.broadcast.StringListJsonConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;

@Entity
@Table(name = "instagram_posts")
public class InstagramPostJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "status", nullable = false)
  private String status;

  @Column(name = "generation_started_at")
  private Instant generationStartedAt;

  @Column(name = "palette", nullable = false)
  private String palette;

  @Convert(converter = SlideListJsonConverter.class)
  @Column(name = "slides", columnDefinition = "text", nullable = false)
  private List<SlideListJsonConverter.SlideJson> slides;

  @Column(name = "carousel_requested", nullable = false)
  private boolean carouselRequested;

  @Column(name = "design_mode", nullable = false, length = 16)
  private String designMode;

  @Column(name = "caption", columnDefinition = "text", nullable = false)
  private String caption;

  @Convert(converter = StringListJsonConverter.class)
  @Column(name = "hashtags", columnDefinition = "text")
  private List<String> hashtags;

  @Column(name = "owner_note", columnDefinition = "text")
  private String ownerNote;

  @Column(name = "design_note", columnDefinition = "text")
  private String designNote;

  @Column(name = "scheduled_at")
  private Instant scheduledAt;

  @Column(name = "scheduled_timezone")
  private String scheduledTimezone;

  @Column(name = "ig_media_id")
  private String igMediaId;

  @Column(name = "published_at")
  private Instant publishedAt;

  @Column(name = "failure_reason", columnDefinition = "text")
  private String failureReason;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected InstagramPostJpaEntity() {}

  public InstagramPostJpaEntity(
      String id,
      String botId,
      String status,
      Instant generationStartedAt,
      String palette,
      List<SlideListJsonConverter.SlideJson> slides,
      boolean carouselRequested,
      String designMode,
      String caption,
      List<String> hashtags,
      String ownerNote,
      String designNote,
      Instant scheduledAt,
      String scheduledTimezone,
      String igMediaId,
      Instant publishedAt,
      String failureReason,
      Instant createdAt) {
    this.id = id;
    this.botId = botId;
    this.status = status;
    this.generationStartedAt = generationStartedAt;
    this.palette = palette;
    this.slides = slides;
    this.carouselRequested = carouselRequested;
    this.designMode = designMode;
    this.caption = caption;
    this.hashtags = hashtags;
    this.ownerNote = ownerNote;
    this.designNote = designNote;
    this.scheduledAt = scheduledAt;
    this.scheduledTimezone = scheduledTimezone;
    this.igMediaId = igMediaId;
    this.publishedAt = publishedAt;
    this.failureReason = failureReason;
    this.createdAt = createdAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getStatus() { return status; }
  public Instant getGenerationStartedAt() { return generationStartedAt; }
  public String getPalette() { return palette; }
  public List<SlideListJsonConverter.SlideJson> getSlides() { return slides == null ? List.of() : slides; }
  public boolean isCarouselRequested() { return carouselRequested; }
  public String getDesignMode() { return designMode; }
  public String getCaption() { return caption; }
  public List<String> getHashtags() { return hashtags == null ? List.of() : hashtags; }
  public String getOwnerNote() { return ownerNote; }
  public String getDesignNote() { return designNote; }
  public Instant getScheduledAt() { return scheduledAt; }
  public String getScheduledTimezone() { return scheduledTimezone; }
  public String getIgMediaId() { return igMediaId; }
  public Instant getPublishedAt() { return publishedAt; }
  public String getFailureReason() { return failureReason; }
  public Instant getCreatedAt() { return createdAt; }
}
