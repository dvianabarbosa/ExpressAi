package com.expressai.web.instagram;

import com.expressai.application.port.in.ListInstagramGridUseCase.GridCell;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.instagram.InstagramTemplate;
import com.expressai.domain.instagram.TemplateField;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class InstagramLabDtos {

  private InstagramLabDtos() {}

  /** One image of a Lab post on the wire: which artboard produced it, the copy on it, and
   *  whether the owner retouched it. Deliberately does not carry {@code imageKey} or a presigned
   *  URL: the storage key is an internal detail and a signed URL is a bearer credential for the
   *  object, minted fresh (and only) by {@code GET .../preview-url} so it never sits inside a
   *  cached list response. */
  public record SlideResponse(
      String templateKey, Map<String, String> fields, boolean customImage, boolean hasPhoto) {

    public static SlideResponse from(InstagramPost.Slide slide) {
      return new SlideResponse(
          slide.templateKey(), slide.fields(), slide.customImage(), slide.photoKey() != null);
    }
  }

  /** The wire shape of a Lab post: one or more slides, in order. {@code designMode} is the
   *  post's {@code DesignMode} name — {@code "TEMPLATE"} or {@code "AI"} — chosen at generate
   *  and never changed by an edit; the dashboard reads it to decide whether a slide offers
   *  "regenerate photo" or "regenerate design". */
  public record PostResponse(
      String id,
      String status,
      String palette,
      List<SlideResponse> slides,
      String caption,
      List<String> hashtags,
      String ownerNote,
      Instant scheduledAt,
      String scheduledTimezone,
      String igMediaId,
      Instant publishedAt,
      String failureReason,
      Instant createdAt,
      String designMode) {

    public static PostResponse from(InstagramPost post) {
      return new PostResponse(
          post.id().value(),
          post.status().name(),
          post.palette(),
          post.slides().stream().map(SlideResponse::from).toList(),
          post.caption(),
          post.hashtags(),
          post.ownerNote().orElse(null),
          post.scheduledAt().orElse(null),
          post.scheduledTimezone().orElse(null),
          post.igMediaId().orElse(null),
          post.publishedAt().orElse(null),
          post.failureReason().orElse(null),
          post.createdAt(),
          post.designMode().name());
    }
  }

  /** @param designMode {@code null} or {@code "TEMPLATE"} for the hand-designed artboards (the
   *                    default); {@code "AI"} to hand the whole card to the image model. Any
   *                    other value is a 400 — see {@code InstagramLabController#generate}. */
  public record GenerateRequest(
      String ownerNote, String designNote, Boolean carousel, String designMode) {}

  public record SlideEditRequest(
      @NotBlank String templateKey, @NotNull Map<String, String> fields, Integer sourceIndex) {}

  public record EditRequest(
      @NotBlank String palette,
      @NotNull @Valid List<SlideEditRequest> slides,
      String caption,
      List<String> hashtags) {}

  public record ScheduleRequest(@NotNull LocalDateTime localDateTime, @NotBlank String timezone) {}

  public record PreviewUrlResponse(String url) {}

  public record TemplateFieldResponse(String name, int maxChars, boolean required) {

    public static TemplateFieldResponse from(TemplateField field) {
      return new TemplateFieldResponse(field.name(), field.maxChars(), field.required());
    }
  }

  /** The template contract, mirrored from {@code InstagramTemplates.ALL} so the dashboard's
   *  character counters read the same source of truth as the schema and the renderer instead of
   *  a second hard-coded copy. */
  /** What the Lab needs on load: the template contract, whether rendering is currently switched
   *  on, and the requesting bot owner's monthly generation quota. The rendering flag and the
   *  quota fields ride here rather than their own endpoints so the client learns them in the
   *  fetch it already makes — the flag lets it disable Generate and Re-render with an
   *  explanation instead of letting the owner click into a 409, and the quota fields let it show
   *  usage before the owner spends a generation that would be refused.
   *
   *  <p>{@code monthlyQuota} is {@code null} for an unlimited plan (CUSTOM); otherwise it is the
   *  plan's monthly ceiling. {@code generationsUsedThisMonth} counts every generation the owner
   *  has made this UTC calendar month, across all of their bots. */
  public record LabContractResponse(
      List<TemplateResponse> templates,
      List<TemplateResponse> carouselTemplates,
      boolean renderingEnabled,
      Integer monthlyQuota,
      int generationsUsedThisMonth) {}

  /** One artboard on the contract.
   *
   *  <p>{@code retired} marks an artboard a fresh generation no longer offers but an
   *  already-saved post may still be drawn on — the photo templates, since {@code
   *  InstagramTemplates.generationSingles()}/{@code generationCarousel()} dropped them. Such a
   *  template rides the contract anyway because this endpoint is the only channel a template's
   *  field limits travel on: without it the dashboard could not render the fields panel for a
   *  legacy photo post at all. The dashboard keeps retired entries out of its pickers and uses
   *  them only to resolve a stored slide's limits. */
  public record TemplateResponse(
      String key,
      String displayName,
      List<TemplateFieldResponse> fields,
      List<String> palettes,
      boolean retired) {

    /** Every caller states the flag: whether an artboard is still offered is the controller's
     *  call, not this record's, and a defaulting overload would let a new call site quietly
     *  publish a retired artboard as an offered one. */
    public static TemplateResponse from(InstagramTemplate template, boolean retired) {
      return new TemplateResponse(
          template.key(),
          template.displayName(),
          template.fields().stream().map(TemplateFieldResponse::from).toList(),
          template.palettes(),
          retired);
    }
  }

  public record GridCellResponse(String imageUrl, Instant takenAt) {

    public static GridCellResponse from(GridCell cell) {
      return new GridCellResponse(cell.imageUrl(), cell.takenAt());
    }
  }
}
