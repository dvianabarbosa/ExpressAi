package com.expressai.domain.entity;

import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** One Instagram Lab post: the creative brief the model produced, the rendered image it points
 *  at, and where that post is in its lifecycle.
 *
 *  <p>The brief is stored, not just the JPEG, so editing a headline re-renders from the stored
 *  fields instead of costing a second model call — and so a later phase can regenerate a post
 *  from the same inputs.
 *
 *  <p>Editing is allowed only while the post is still the owner's ({@link
 *  InstagramPostStatus#DRAFT} or {@link InstagramPostStatus#SCHEDULED}). Once a publish is in
 *  flight the image bytes are already on their way to Meta, so mutating the row would describe
 *  something other than what was posted. */
public final class InstagramPost {

  /** How far ahead a post may be scheduled. Beyond this the stored access token is likely to
   *  have been rotated or revoked, and a queue nobody remembers filling is worse than a limit. */
  public static final int MAX_SCHEDULE_HORIZON_DAYS = 60;

  /** One image of the post: which artboard produced it (or started it, when the owner retouched),
   *  the copy on it, and the object key of its current bytes. Immutable — replacements build a new
   *  record via {@link #withImage}.
   *
   *  <p>{@code photoKey} is the object key of the source photo this slide's artboard was rendered
   *  from — the Gemini-generated illustration, or the owner's own upload — kept separate from
   *  {@code imageKey} (the rendered composite) so a retouch or a re-render can be traced back to
   *  the picture it started from. Nullable: older slides and non-photo templates never had one. */
  public record Slide(String templateKey, Map<String, String> fields, String imageKey,
                      boolean customImage, String photoKey) {
    public Slide {
      if (templateKey == null || templateKey.isBlank()) {
        throw new IllegalArgumentException("templateKey must not be blank");
      }
      if (imageKey == null || imageKey.isBlank()) {
        throw new IllegalArgumentException("imageKey must not be blank");
      }
      fields = Map.copyOf(Objects.requireNonNull(fields, "fields"));
    }

    public Slide(String templateKey, Map<String, String> fields, String imageKey,
                 boolean customImage) {
      this(templateKey, fields, imageKey, customImage, null);
    }

    public Slide withImage(String imageKey, boolean customImage) {
      return new Slide(templateKey, fields, imageKey, customImage, photoKey);
    }

    /** The slide's source picture changed (generated anew, or the owner's own photo). */
    public Slide withPhoto(String photoKey) {
      return new Slide(templateKey, fields, imageKey, customImage, photoKey);
    }
  }

  /** The Content Publishing API refuses more than 10 children on a carousel container, so the
   *  entity refuses to hold more — the publish path never has to re-check. */
  public static final int MAX_SLIDES = 10;

  private final InstagramPostId id;
  private final BotId botId;
  private final Instant createdAt;
  private String palette;
  private List<Slide> slides;
  private String caption;
  private List<String> hashtags;
  private final String ownerNote;
  /** The owner's visual steer for an AI-designed post, captured before generation like the note
   *  and persisted with the row so a retry regenerates from the same direction. */
  private String designNote;
  private InstagramPostStatus status;
  private Instant generationStartedAt;
  private Instant scheduledAt;
  private String scheduledTimezone;
  private String igMediaId;
  private Instant publishedAt;
  private String failureReason;
  private final boolean carouselRequested;
  private final DesignMode designMode;

  private InstagramPost(
      InstagramPostId id, BotId botId, Instant createdAt, String ownerNote,
      boolean carouselRequested, DesignMode designMode) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.ownerNote = ownerNote;
    this.carouselRequested = carouselRequested;
    this.designMode = Objects.requireNonNullElse(designMode, DesignMode.TEMPLATE);
  }

  public static InstagramPost draft(
      InstagramPostId id, BotId botId, String palette, List<Slide> slides,
      String caption, List<String> hashtags, String ownerNote, Instant createdAt) {
    InstagramPost post = new InstagramPost(id, botId, createdAt, ownerNote, false, DesignMode.TEMPLATE);
    post.palette = requireNonBlank(palette, "palette");
    post.slides = validSlides(slides, false);
    post.caption = caption == null ? "" : caption;
    post.hashtags = List.copyOf(hashtags == null ? List.of() : hashtags);
    post.status = InstagramPostStatus.DRAFT;
    return post;
  }

  /** A row created the moment the owner clicks Generate, before any model has run. Everything
   *  creative is pending; only the intent (single or carousel), the design mode, and the note
   *  are known. The placeholder palette is never rendered — no consumer reads palette before
   *  DRAFT. */
  public static InstagramPost generating(
      InstagramPostId id, BotId botId, String ownerNote, boolean carousel, DesignMode designMode,
      Instant createdAt) {
    return generating(id, botId, ownerNote, null, carousel, designMode, createdAt);
  }

  /** As above, with the owner's visual steer for an AI-designed post ({@code designNote}, may be
   *  null) captured alongside the note. */
  public static InstagramPost generating(
      InstagramPostId id, BotId botId, String ownerNote, String designNote, boolean carousel,
      DesignMode designMode, Instant createdAt) {
    InstagramPost post = new InstagramPost(id, botId, createdAt, ownerNote, carousel, designMode);
    post.designNote = designNote;
    post.palette = "pending";
    post.slides = List.of();
    post.caption = "";
    post.hashtags = List.of();
    post.status = InstagramPostStatus.GENERATING;
    // The sweeper's own clock: distinct from createdAt so a retry (which restarts generation
    // without touching createdAt) can refresh it independently — see markRetrying.
    post.generationStartedAt = createdAt;
    return post;
  }

  /** Back-compat rehydration for callers from before the design note existed. */
  public static InstagramPost rehydrate(
      InstagramPostId id, BotId botId, String palette, List<Slide> slides,
      String caption, List<String> hashtags, String ownerNote, InstagramPostStatus status,
      Instant generationStartedAt, Instant scheduledAt, String scheduledTimezone,
      String igMediaId, Instant publishedAt, String failureReason, Instant createdAt,
      boolean carouselRequested, DesignMode designMode) {
    return rehydrate(id, botId, palette, slides, caption, hashtags, ownerNote, null, status,
        generationStartedAt, scheduledAt, scheduledTimezone, igMediaId, publishedAt,
        failureReason, createdAt, carouselRequested, designMode);
  }

  /** Rehydration hook for the persistence adapter — bypasses the lifecycle guards on purpose. */
  public static InstagramPost rehydrate(
      InstagramPostId id, BotId botId, String palette, List<Slide> slides,
      String caption, List<String> hashtags, String ownerNote, String designNote,
      InstagramPostStatus status,
      Instant generationStartedAt, Instant scheduledAt, String scheduledTimezone,
      String igMediaId, Instant publishedAt, String failureReason, Instant createdAt,
      boolean carouselRequested, DesignMode designMode) {
    InstagramPost post = new InstagramPost(id, botId, createdAt, ownerNote, carouselRequested,
        Objects.requireNonNullElse(designMode, DesignMode.TEMPLATE));
    post.designNote = designNote;
    post.palette = palette;
    post.status = Objects.requireNonNull(status, "status");
    post.slides = validSlides(slides,
        post.status == InstagramPostStatus.GENERATING || post.status == InstagramPostStatus.FAILED);
    post.caption = caption == null ? "" : caption;
    post.hashtags = List.copyOf(hashtags == null ? List.of() : hashtags);
    post.generationStartedAt = generationStartedAt;
    post.scheduledAt = scheduledAt;
    post.scheduledTimezone = scheduledTimezone;
    post.igMediaId = igMediaId;
    post.publishedAt = publishedAt;
    post.failureReason = failureReason;
    return post;
  }

  public void schedule(Instant at, String timezone, Instant now) {
    requireEditable();
    Objects.requireNonNull(at, "at");
    Objects.requireNonNull(now, "now");
    ZoneId.of(requireNonBlank(timezone, "timezone")); // rejects a bogus zone here, not at fire time
    if (!at.isAfter(now)) {
      throw new IllegalArgumentException("cannot schedule an Instagram post in the past");
    }
    if (at.isAfter(now.plus(Duration.ofDays(MAX_SCHEDULE_HORIZON_DAYS)))) {
      throw new IllegalArgumentException(
          "cannot schedule an Instagram post more than " + MAX_SCHEDULE_HORIZON_DAYS + " days out");
    }
    this.scheduledAt = at;
    this.scheduledTimezone = timezone;
    this.status = InstagramPostStatus.SCHEDULED;
    this.failureReason = null;
  }

  public void cancelSchedule() {
    requireEditable();
    this.scheduledAt = null;
    this.scheduledTimezone = null;
    this.failureReason = null;
    this.status = InstagramPostStatus.DRAFT;
  }

  public void markPublishing() {
    this.status = InstagramPostStatus.PUBLISHING;
  }

  public void markPublished(String igMediaId, Instant now) {
    this.igMediaId = igMediaId;
    this.publishedAt = Objects.requireNonNull(now, "now");
    this.failureReason = null;
    this.status = InstagramPostStatus.PUBLISHED;
  }

  public void markFailed(String reason) {
    this.failureReason = reason;
    this.status = InstagramPostStatus.FAILED;
  }

  public void replaceSlides(String palette, List<Slide> slides) {
    requireEditable();
    this.palette = requireNonBlank(palette, "palette");
    this.slides = validSlides(slides, false);
  }

  /** Legal only from {@link InstagramPostStatus#GENERATING}: the model finished and the post is
   *  ready for the owner to review. */
  public void completeGeneration(
      String palette, List<Slide> slides, String caption, List<String> hashtags) {
    if (status != InstagramPostStatus.GENERATING) {
      throw new IllegalStateException(
          "only a GENERATING post can complete generation, not " + status);
    }
    this.palette = requireNonBlank(palette, "palette");
    this.slides = validSlides(slides, false);
    this.caption = caption == null ? "" : caption;
    this.hashtags = List.copyOf(hashtags == null ? List.of() : hashtags);
    this.failureReason = null;
    this.status = InstagramPostStatus.DRAFT;
  }

  /** Legal only from {@link InstagramPostStatus#GENERATING}: the model call (or the render that
   *  followed it) failed. Slides stay as they are — possibly still empty. */
  public void markGenerationFailed(String reason) {
    if (status != InstagramPostStatus.GENERATING) {
      throw new IllegalStateException(
          "only a GENERATING post can fail generation, not " + status);
    }
    this.failureReason = reason;
    this.status = InstagramPostStatus.FAILED;
  }

  /** Legal only from {@link InstagramPostStatus#FAILED}: the owner asked to try generation again.
   *
   *  <p>{@code now} refreshes {@link #generationStartedAt}. A retried row is typically already
   *  older than the stuck-row sweeper's timeout — the FAILED status sitting there for a while is
   *  often exactly why the owner is retrying — so if the sweeper kept keying off {@code
   *  createdAt} it would fail the freshly-submitted worker out on the very next tick, racing its
   *  completion save. Refreshing the clock here is what keeps a retry indistinguishable from a
   *  fresh generation as far as the sweeper is concerned. */
  public void markRetrying(Instant now) {
    if (status != InstagramPostStatus.FAILED) {
      throw new IllegalStateException("only a FAILED post can retry generation, not " + status);
    }
    this.failureReason = null;
    this.generationStartedAt = Objects.requireNonNull(now, "now");
    this.status = InstagramPostStatus.GENERATING;
  }

  /** Legal only from {@link InstagramPostStatus#GENERATING}: a worker has just picked this row
   *  up and is starting the real work, so the stuck-row clock restarts from here.
   *
   *  <p>{@link #generating} stamps the moment the row was <em>created</em>, which is also the
   *  moment it was queued. Under a burst, the queue wait is time the row spends waiting for a
   *  free pool thread — no model call, no render, nothing that can hang — yet it was being
   *  charged against the sweeper's timeout, so a run could be failed out having barely started.
   *  The sweep is meant to measure work, not queue: this refresh is what makes it do that. */
  public void refreshGenerationStart(Instant now) {
    if (status != InstagramPostStatus.GENERATING) {
      throw new IllegalStateException(
          "only a GENERATING post can refresh its generation start, not " + status);
    }
    this.generationStartedAt = Objects.requireNonNull(now, "now");
  }

  public boolean carouselRequested() { return carouselRequested; }

  public DesignMode designMode() { return designMode; }

  public void replaceImage(int slideIndex, String imageKey) {
    requireEditable();
    if (slideIndex < 0 || slideIndex >= slides.size()) {
      throw new IllegalArgumentException(
          "slide index " + slideIndex + " is out of range for a post with "
              + slides.size() + " slides");
    }
    List<Slide> next = new ArrayList<>(slides);
    next.set(slideIndex, slides.get(slideIndex).withImage(requireNonBlank(imageKey, "imageKey"), true));
    this.slides = List.copyOf(next);
  }

  public List<Slide> slides() { return slides; }

  /** {@code allowEmpty} lets {@link #rehydrate} load a {@link InstagramPostStatus#GENERATING} or
   *  {@link InstagramPostStatus#FAILED} row that never got any slides — every other caller
   *  ({@link #draft}, {@link #replaceSlides}, {@link #completeGeneration}) requires 1–10. */
  private static List<Slide> validSlides(List<Slide> slides, boolean allowEmpty) {
    Objects.requireNonNull(slides, "slides");
    if ((slides.isEmpty() && !allowEmpty) || slides.size() > MAX_SLIDES) {
      throw new IllegalArgumentException(
          "an Instagram post needs between 1 and " + MAX_SLIDES + " slides, got " + slides.size());
    }
    return List.copyOf(slides);
  }

  public void replaceCaption(String caption, List<String> hashtags) {
    requireEditable();
    this.caption = caption == null ? "" : caption;
    this.hashtags = List.copyOf(hashtags == null ? List.of() : hashtags);
  }

  /** Whether this post is still the owner's to change. The single source of truth for the
   *  DRAFT/SCHEDULED/FAILED editable set — callers that want to short-circuit before doing
   *  expensive work (a Chromium render, an S3 upload) ahead of a mutation should check this
   *  instead of re-deriving the status list, so the two can never drift apart.
   *
   *  <p>Also requires at least one slide: a FAILED row from a generation that never produced any
   *  creative (or a GENERATING row, though that one is excluded by status alone) has nothing an
   *  owner could edit. */
  public boolean isEditable() {
    return (status == InstagramPostStatus.DRAFT
        || status == InstagramPostStatus.SCHEDULED
        || status == InstagramPostStatus.FAILED)
        && !slides.isEmpty();
  }

  private void requireEditable() {
    if (!isEditable()) {
      throw new IllegalStateException("an Instagram post in " + status + " can no longer be edited");
    }
  }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }

  public InstagramPostId id() { return id; }

  public BotId botId() { return botId; }

  public InstagramPostStatus status() { return status; }

  public String palette() { return palette; }

  public String caption() { return caption; }

  public List<String> hashtags() { return hashtags; }

  public Optional<String> ownerNote() { return Optional.ofNullable(ownerNote); }

  public Optional<String> designNote() { return Optional.ofNullable(designNote); }

  /** When this row last entered {@link InstagramPostStatus#GENERATING} — a fresh {@link
   *  #generating} or a {@link #markRetrying} — read by the stuck-row sweeper instead of {@link
   *  #createdAt} so a retry restarts its own timeout clock. Empty for a row that has never
   *  generated (e.g. loaded straight into {@code DRAFT} by {@link #rehydrate}). */
  public Optional<Instant> generationStartedAt() { return Optional.ofNullable(generationStartedAt); }

  public Optional<Instant> scheduledAt() { return Optional.ofNullable(scheduledAt); }

  public Optional<String> scheduledTimezone() { return Optional.ofNullable(scheduledTimezone); }

  public Optional<String> igMediaId() { return Optional.ofNullable(igMediaId); }

  public Optional<Instant> publishedAt() { return Optional.ofNullable(publishedAt); }

  public Optional<String> failureReason() { return Optional.ofNullable(failureReason); }

  public Instant createdAt() { return createdAt; }
}
