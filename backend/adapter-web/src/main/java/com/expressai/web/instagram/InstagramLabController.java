package com.expressai.web.instagram;

import com.expressai.application.port.in.DeleteInstagramPostUseCase;
import com.expressai.application.port.in.EditInstagramPostUseCase;
import com.expressai.application.port.in.GenerateInstagramPostUseCase;
import com.expressai.application.port.in.InstagramPostPreviewUrlUseCase;
import com.expressai.application.port.in.ListInstagramGridUseCase;
import com.expressai.application.port.in.PublishInstagramLabPostUseCase;
import com.expressai.application.port.in.RegenerateSlideDesignUseCase;
import com.expressai.application.port.in.RegenerateSlidePhotoUseCase;
import com.expressai.application.port.in.ReplaceInstagramPostImageUseCase;
import com.expressai.application.port.in.ReplaceSlidePhotoUseCase;
import com.expressai.application.port.in.RetryInstagramGenerationUseCase;
import com.expressai.application.port.in.ScheduleInstagramPostUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.service.InstagramLabQuotas;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.AccountPlan;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.instagram.InstagramTemplate;
import com.expressai.domain.instagram.InstagramTemplates;
import com.expressai.web.instagram.InstagramLabDtos.EditRequest;
import com.expressai.web.instagram.InstagramLabDtos.GenerateRequest;
import com.expressai.web.instagram.InstagramLabDtos.GridCellResponse;
import com.expressai.web.instagram.InstagramLabDtos.PostResponse;
import com.expressai.web.instagram.InstagramLabDtos.PreviewUrlResponse;
import com.expressai.web.instagram.InstagramLabDtos.ScheduleRequest;
import com.expressai.web.instagram.InstagramLabDtos.LabContractResponse;
import com.expressai.web.instagram.InstagramLabDtos.TemplateResponse;
import com.expressai.web.security.CurrentUser;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Exposes Instagram Lab over HTTP: generate, edit, publish, schedule/cancel, delete, the
 *  preview-url mint, the read-only template contract, and the grid preview. Error mapping (bad
 *  request / conflict / not found / forbidden) is handled entirely by {@code
 *  RestExceptionHandler} against the exceptions the use cases already throw — this controller
 *  does not catch and rewrap anything.
 *
 *  <p>{@code list} is the one verb with no dedicated use case: it goes straight to {@link
 *  BotRepository} and {@link InstagramPostRepository}, the same way {@code ConversationController}
 *  reads through repositories directly for simple, ownership-guarded reads that carry no other
 *  business logic. {@code delete} does not follow that precedent — {@code
 *  ConversationController}'s own {@code @DeleteMapping}s route through dedicated use cases, and so
 *  does every other Lab mutation, so {@code delete} does too via {@link DeleteInstagramPostUseCase}. */
@RestController
@RequestMapping("/api/bots/{botId}/instagram-lab")
public class InstagramLabController {

  /** Newest-first cap for the Lab's own post list; the grid preview has its own, smaller limit. */
  private static final int POST_LIST_LIMIT = 50;

  private final GenerateInstagramPostUseCase generatePost;
  private final EditInstagramPostUseCase editPost;
  private final PublishInstagramLabPostUseCase publishPost;
  private final ScheduleInstagramPostUseCase schedulePost;
  private final ReplaceInstagramPostImageUseCase replacePostImage;
  private final ReplaceSlidePhotoUseCase replaceSlidePhoto;
  private final RegenerateSlidePhotoUseCase regenerateSlidePhoto;
  private final RegenerateSlideDesignUseCase regenerateSlideDesign;
  private final InstagramPostPreviewUrlUseCase previewUrls;
  private final ListInstagramGridUseCase recentGrid;
  private final DeleteInstagramPostUseCase deletePost;
  private final RetryInstagramGenerationUseCase retryGeneration;
  private final BotRepository bots;
  private final InstagramPostRepository posts;
  private final UserRepository users;
  private final InstagramLabQuotas quotas;
  private final boolean renderingEnabled;

  public InstagramLabController(
      GenerateInstagramPostUseCase generatePost,
      EditInstagramPostUseCase editPost,
      PublishInstagramLabPostUseCase publishPost,
      ScheduleInstagramPostUseCase schedulePost,
      ReplaceInstagramPostImageUseCase replacePostImage,
      ReplaceSlidePhotoUseCase replaceSlidePhoto,
      RegenerateSlidePhotoUseCase regenerateSlidePhoto,
      RegenerateSlideDesignUseCase regenerateSlideDesign,
      InstagramPostPreviewUrlUseCase previewUrls,
      ListInstagramGridUseCase recentGrid,
      DeleteInstagramPostUseCase deletePost,
      RetryInstagramGenerationUseCase retryGeneration,
      BotRepository bots,
      InstagramPostRepository posts,
      UserRepository users,
      InstagramLabQuotas quotas,
      @Value("${expressai.features.instagram-lab-enabled:false}") boolean renderingEnabled) {
    this.generatePost = generatePost;
    this.editPost = editPost;
    this.publishPost = publishPost;
    this.schedulePost = schedulePost;
    this.replacePostImage = replacePostImage;
    this.replaceSlidePhoto = replaceSlidePhoto;
    this.regenerateSlidePhoto = regenerateSlidePhoto;
    this.regenerateSlideDesign = regenerateSlideDesign;
    this.previewUrls = previewUrls;
    this.recentGrid = recentGrid;
    this.deletePost = deletePost;
    this.retryGeneration = retryGeneration;
    this.bots = bots;
    this.posts = posts;
    this.users = users;
    this.quotas = quotas;
    this.renderingEnabled = renderingEnabled;
  }

  @GetMapping("/posts")
  public List<PostResponse> list(@CurrentUser UserId userId, @PathVariable("botId") String botId) {
    BotId bid = BotId.of(botId);
    requireOwnedBot(userId, bid);
    return posts.findByBotId(bid, POST_LIST_LIMIT).stream().map(PostResponse::from).toList();
  }

  /** The template contract ({@code InstagramTemplates.ALL}), so the dashboard's character
   *  counters read the same source of truth as the schema and the renderer rather than a second
   *  hard-coded copy — plus the requesting bot's owner's monthly generation quota and usage.
   *  The templates themselves are static, but the response now carries account data (the owner's
   *  plan-derived quota and this month's usage), so the endpoint is ownership-gated like every
   *  other bot-scoped read here. */
  @GetMapping("/templates")
  public LabContractResponse templates(
      @CurrentUser UserId userId, @PathVariable("botId") String botId) {
    BotId bid = BotId.of(botId);
    Bot bot = requireOwnedBot(userId, bid);

    AccountPlan plan = users.findById(bot.ownerId()).map(User::plan).orElse(AccountPlan.FREE);
    Integer monthlyQuota = quotas.unlimited(plan) ? null : quotas.monthlyQuota(plan);
    int used = posts.countCreatedByOwnerSince(
        bot.ownerId(), InstagramLabQuotas.monthStartUtc(Instant.now()));

    return new LabContractResponse(
        contractFamily(InstagramTemplates.generationSingles(), InstagramTemplates.ALL),
        contractFamily(InstagramTemplates.generationCarousel(), InstagramTemplates.CAROUSEL),
        renderingEnabled,
        monthlyQuota,
        used);
  }

  /** One family of artboards as the dashboard needs it: the ones a fresh generation offers,
   *  followed by the photo templates it no longer does, marked {@code retired}.
   *
   *  <p>The retired ones have to ride along. A post saved before photo templates left generation
   *  is still editable — {@code InstagramTemplates.byKey} resolves it, the renderer draws it —
   *  but the dashboard's fields panel reads every limit off this contract and nothing else, so
   *  omitting them would leave such a post with no editable copy at all. The dashboard filters
   *  them out of its pickers instead. Derived from the family list through {@code
   *  isPhotoTemplate} rather than named key by key, so adding or retiring a photo artboard needs
   *  no change here. The {@code ai-design} pseudo-template stays off the contract entirely: it is
   *  in neither family list, and the dashboard mirrors its limits locally. */
  private static List<TemplateResponse> contractFamily(
      List<InstagramTemplate> offered, List<InstagramTemplate> family) {
    return Stream.concat(
        offered.stream().map(t -> TemplateResponse.from(t, false)),
        family.stream()
            .filter(t -> InstagramTemplates.isPhotoTemplate(t.key()))
            .map(t -> TemplateResponse.from(t, true))).toList();
  }

  @PostMapping("/generate")
  public PostResponse generate(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @RequestBody(required = false) GenerateRequest request) {
    String ownerNote = request == null ? null : request.ownerNote();
    // null or "TEMPLATE" -> TEMPLATE, "AI" -> AI; anything else is a 400 via the
    // IllegalArgumentException DesignMode.valueOf throws on a bad name — RestExceptionHandler
    // maps that to bad_request the same as every other use-case guard.
    DesignMode designMode = request == null || request.designMode() == null
        ? DesignMode.TEMPLATE
        : DesignMode.valueOf(request.designMode().toUpperCase(java.util.Locale.ROOT));
    InstagramPost post = generatePost.generate(new GenerateInstagramPostUseCase.Command(
        userId, BotId.of(botId), ownerNote,
        request == null ? null : request.designNote(),
        request != null && Boolean.TRUE.equals(request.carousel()), designMode));
    return PostResponse.from(post);
  }

  @PatchMapping("/posts/{postId}")
  public PostResponse edit(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @PathVariable("postId") String postId,
      @Valid @RequestBody EditRequest request) {
    InstagramPost post = editPost.edit(new EditInstagramPostUseCase.Command(
        userId,
        BotId.of(botId),
        InstagramPostId.of(postId),
        request.palette(),
        request.slides().stream()
            .map(s -> new EditInstagramPostUseCase.SlideEdit(
                s.templateKey(), s.fields(), s.sourceIndex()))
            .toList(),
        request.caption(),
        request.hashtags()));
    return PostResponse.from(post);
  }

  @PostMapping("/posts/{postId}/publish")
  public PostResponse publish(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @PathVariable("postId") String postId) {
    InstagramPost post = publishPost.publish(new PublishInstagramLabPostUseCase.Command(
        userId, BotId.of(botId), InstagramPostId.of(postId)));
    return PostResponse.from(post);
  }

  @PostMapping("/posts/{postId}/schedule")
  public PostResponse schedule(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @PathVariable("postId") String postId,
      @Valid @RequestBody ScheduleRequest request) {
    InstagramPost post = schedulePost.schedule(new ScheduleInstagramPostUseCase.Command(
        userId,
        BotId.of(botId),
        InstagramPostId.of(postId),
        request.localDateTime(),
        request.timezone()));
    return PostResponse.from(post);
  }

  @PostMapping("/posts/{postId}/cancel")
  public PostResponse cancel(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @PathVariable("postId") String postId) {
    InstagramPost post =
        schedulePost.cancel(userId, BotId.of(botId), InstagramPostId.of(postId));
    return PostResponse.from(post);
  }

  /** Retries generation for a post whose previous attempt failed before producing any creative.
   *  See {@link RetryInstagramGenerationUseCase} for the FAILED-with-empty-slides eligibility
   *  rule. */
  @PostMapping("/posts/{postId}/retry-generate")
  public PostResponse retryGenerate(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @PathVariable("postId") String postId) {
    InstagramPost post = retryGeneration.retry(new RetryInstagramGenerationUseCase.Command(
        userId, BotId.of(botId), InstagramPostId.of(postId)));
    return PostResponse.from(post);
  }

  @DeleteMapping("/posts/{postId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @PathVariable("postId") String postId) {
    deletePost.delete(new DeleteInstagramPostUseCase.Command(
        userId, BotId.of(botId), InstagramPostId.of(postId)));
  }

  /** Replaces the rendered image with an owner-uploaded JPEG (a retouched export). The bytes
   *  ride a multipart part named {@code file}; format and size are validated by the use case. */
  @PostMapping(path = "/posts/{postId}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public PostResponse replaceImage(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @PathVariable("postId") String postId,
      @RequestParam(value = "slide", defaultValue = "0") int slide,
      @RequestParam("file") MultipartFile file) throws IOException {
    InstagramPost post = replacePostImage.replace(new ReplaceInstagramPostImageUseCase.Command(
        userId, BotId.of(botId), InstagramPostId.of(postId), slide, file.getBytes()));
    return PostResponse.from(post);
  }

  /** Replaces one slide's underlying photo — JPEG or PNG — and re-renders that slide from it.
   *  Only legal on a photo-template slide ({@link InstagramTemplates#isPhotoTemplate}); the bytes
   *  ride a multipart part named {@code file}, same as {@link #replaceImage}. Distinct from that
   *  endpoint: this one swaps the picture the artboard draws, not the rendered composite. */
  @PostMapping(path = "/posts/{postId}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public PostResponse replaceSlidePhoto(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @PathVariable("postId") String postId,
      @RequestParam(value = "slide", defaultValue = "0") int slide,
      @RequestParam("file") MultipartFile file) throws IOException {
    InstagramPost post = replaceSlidePhoto.replace(new ReplaceSlidePhotoUseCase.Command(
        userId, BotId.of(botId), InstagramPostId.of(postId), slide, file.getBytes(),
        file.getContentType()));
    return PostResponse.from(post);
  }

  /** Regenerates one slide's photo from its stored {@code image_brief} — same guardrails as
   *  {@link #replaceSlidePhoto}, but the picture comes from the image model instead of an upload.
   *  No quota charge: priced as part of the generation the post already spent. */
  @PostMapping("/posts/{postId}/photo/regenerate")
  public PostResponse regenerateSlidePhoto(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @PathVariable("postId") String postId,
      @RequestParam(value = "slide", defaultValue = "0") int slide) {
    InstagramPost post = regenerateSlidePhoto.regenerate(new RegenerateSlidePhotoUseCase.Command(
        userId, BotId.of(botId), InstagramPostId.of(postId), slide));
    return PostResponse.from(post);
  }

  /** Regenerates one AI-designed slide's whole poster from scratch, from its stored {@code
   *  design_brief} — the {@link com.expressai.domain.enums.DesignMode#AI} sibling of {@link
   *  #regenerateSlidePhoto}. No quota charge: priced as part of the generation the post already
   *  spent. */
  @PostMapping("/posts/{postId}/design/regenerate")
  public PostResponse regenerateSlideDesign(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @PathVariable("postId") String postId,
      @RequestParam(value = "slide", defaultValue = "0") int slide) {
    InstagramPost post = regenerateSlideDesign.regenerate(new RegenerateSlideDesignUseCase.Command(
        userId, BotId.of(botId), InstagramPostId.of(postId), slide));
    return PostResponse.from(post);
  }

  @GetMapping("/posts/{postId}/preview-url")
  public PreviewUrlResponse previewUrl(
      @CurrentUser UserId userId,
      @PathVariable("botId") String botId,
      @PathVariable("postId") String postId,
      @RequestParam(value = "slide", defaultValue = "0") int slide) {
    String url = previewUrls.previewUrl(new InstagramPostPreviewUrlUseCase.Command(
        userId, BotId.of(botId), InstagramPostId.of(postId), slide));
    return new PreviewUrlResponse(url);
  }

  @GetMapping("/grid")
  public List<GridCellResponse> grid(
      @CurrentUser UserId userId, @PathVariable("botId") String botId) {
    return recentGrid.list(new ListInstagramGridUseCase.Command(userId, BotId.of(botId))).stream()
        .map(GridCellResponse::from)
        .toList();
  }

  private Bot requireOwnedBot(UserId userId, BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(userId);
    if (!bot.hasCapability(Bot.CAPABILITY_INSTAGRAM_LAB)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INSTAGRAM_LAB);
    }
    return bot;
  }
}
