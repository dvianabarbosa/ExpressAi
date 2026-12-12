package com.expressai.web.instagram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.DeleteInstagramPostUseCase;
import com.expressai.application.port.in.EditInstagramPostUseCase;
import com.expressai.application.port.in.GenerateInstagramPostUseCase;
import com.expressai.application.port.in.InstagramPostPreviewUrlUseCase;
import com.expressai.application.port.in.ListInstagramGridUseCase;
import com.expressai.application.port.in.ListInstagramGridUseCase.GridCell;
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
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(controllers = InstagramLabController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class, InstagramLabQuotas.class})
class InstagramLabControllerTest {

  private static final UserId USER = UserId.of("u_alice");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");

  @Autowired MockMvc mvc;

  @MockitoBean GenerateInstagramPostUseCase generatePost;
  @MockitoBean EditInstagramPostUseCase editPost;
  @MockitoBean PublishInstagramLabPostUseCase publishPost;
  @MockitoBean ScheduleInstagramPostUseCase schedulePost;
  @MockitoBean InstagramPostPreviewUrlUseCase previewUrls;
  @MockitoBean ListInstagramGridUseCase recentGrid;
  @MockitoBean DeleteInstagramPostUseCase deletePost;
  @MockitoBean RetryInstagramGenerationUseCase retryGeneration;
  @MockitoBean ReplaceInstagramPostImageUseCase replaceImage;
  @MockitoBean ReplaceSlidePhotoUseCase replaceSlidePhoto;
  @MockitoBean RegenerateSlidePhotoUseCase regenerateSlidePhoto;
  @MockitoBean RegenerateSlideDesignUseCase regenerateSlideDesign;
  @MockitoBean BotRepository bots;
  @MockitoBean InstagramPostRepository posts;
  @MockitoBean UserRepository users;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @BeforeEach
  void authenticate() {
    AuthenticatedUser principal = new AuthenticatedUser(
        USER, "alice@example.com", "$h", true, List.of());
    SecurityContext ctx = SecurityContextHolder.createEmptyContext();
    ctx.setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    SecurityContextHolder.setContext(ctx);
  }

  private static InstagramPost draftPost(String id, String botId) {
    return InstagramPost.draft(
        InstagramPostId.of(id), BotId.of(botId), "signal-green",
        List.of(new InstagramPost.Slide("offer-card",
            Map.of("headline", "Postre nuevo", "body", "Pide antes de las 11:30"),
            "instagram-lab/" + botId + "/" + id + "-1.jpg", false)),
        "Hoy toca postre.", List.of("#benicassim"), "make it pop", NOW);
  }

  private static Bot ownedBot() {
    Bot bot = Bot.create(BOT_ID, USER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    return bot;
  }

  private static Bot botOwnedBySomeoneElse() {
    Bot bot = Bot.create(BOT_ID, UserId.of("u_someone_else"), "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    return bot;
  }

  private static User userWithPlan(AccountPlan plan) {
    return User.rehydrate(
        USER, Email.of("alice@example.com"), "Alice", "hash", NOW, NOW, NOW, plan);
  }

  @Test
  void generate_returns_the_draft_as_json() throws Exception {
    when(generatePost.generate(any())).thenReturn(draftPost("p_1", "b_1"));

    mvc.perform(post("/api/bots/b_1/instagram-lab/generate").with(csrf())
            .contentType("application/json")
            .content("{\"ownerNote\":\"make it pop\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("p_1"))
        .andExpect(jsonPath("$.status").value("DRAFT"))
        .andExpect(jsonPath("$.slides[0].templateKey").value("offer-card"))
        .andExpect(jsonPath("$.ownerNote").value("make it pop"));
  }

  @Test
  void the_response_never_leaks_the_storage_key_or_a_signed_url() throws Exception {
    when(generatePost.generate(any())).thenReturn(draftPost("p_1", "b_1"));

    MvcResult result = mvc.perform(post("/api/bots/b_1/instagram-lab/generate").with(csrf())
            .contentType("application/json")
            .content("{\"ownerNote\":\"make it pop\"}"))
        .andExpect(status().isOk())
        .andReturn();

    String body = result.getResponse().getContentAsString();
    assertThat(body).doesNotContain("imageKey");
    assertThat(body).doesNotContain("instagram-lab/");
    assertThat(body).doesNotContain("X-Amz-Signature");
  }

  @Test
  void uploading_a_retouched_image_forwards_the_bytes_and_reports_the_custom_mark() throws Exception {
    InstagramPost custom = draftPost("p_1", "b_1");
    custom.replaceImage(0, "instagram-lab/b_1/p_1-2.jpg");
    when(replaceImage.replace(any())).thenReturn(custom);

    byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2};
    MockMultipartFile file = new MockMultipartFile("file", "retouched.jpg", "image/jpeg", jpeg);

    mvc.perform(multipart("/api/bots/b_1/instagram-lab/posts/p_1/image").file(file).with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("p_1"))
        .andExpect(jsonPath("$.slides[0].customImage").value(true));

    ArgumentCaptor<ReplaceInstagramPostImageUseCase.Command> command =
        ArgumentCaptor.forClass(ReplaceInstagramPostImageUseCase.Command.class);
    verify(replaceImage).replace(command.capture());
    assertThat(command.getValue().requesterId()).isEqualTo(USER);
    assertThat(command.getValue().botId()).isEqualTo(BOT_ID);
    assertThat(command.getValue().postId()).isEqualTo(InstagramPostId.of("p_1"));
    assertThat(command.getValue().slideIndex()).isEqualTo(0);
    assertThat(command.getValue().bytes()).isEqualTo(jpeg);
  }

  @Test
  void uploading_a_retouched_image_forwards_the_slide_query_param() throws Exception {
    InstagramPost custom = draftPost("p_1", "b_1");
    when(replaceImage.replace(any())).thenReturn(custom);

    byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2};
    MockMultipartFile file = new MockMultipartFile("file", "retouched.jpg", "image/jpeg", jpeg);

    mvc.perform(multipart("/api/bots/b_1/instagram-lab/posts/p_1/image")
            .file(file).param("slide", "2").with(csrf()))
        .andExpect(status().isOk());

    ArgumentCaptor<ReplaceInstagramPostImageUseCase.Command> command =
        ArgumentCaptor.forClass(ReplaceInstagramPostImageUseCase.Command.class);
    verify(replaceImage).replace(command.capture());
    assertThat(command.getValue().slideIndex()).isEqualTo(2);
  }

  @Test
  void an_upload_without_the_file_part_is_a_bad_request() throws Exception {
    mvc.perform(multipart("/api/bots/b_1/instagram-lab/posts/p_1/image").with(csrf()))
        .andExpect(status().isBadRequest());
    verify(replaceImage, never()).replace(any());
  }

  @Test
  void uploading_a_slide_photo_forwards_the_bytes_content_type_and_slide_query() throws Exception {
    InstagramPost withPhoto = draftPostWithPhotoSlide();
    when(replaceSlidePhoto.replace(any())).thenReturn(withPhoto);

    byte[] png = {(byte) 0x89, 'P', 'N', 'G', 1, 2};
    MockMultipartFile file = new MockMultipartFile("file", "photo.png", "image/png", png);

    mvc.perform(multipart("/api/bots/b_1/instagram-lab/posts/p_1/photo")
            .file(file).param("slide", "1").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("p_1"))
        .andExpect(jsonPath("$.slides[1].hasPhoto").value(true));

    ArgumentCaptor<ReplaceSlidePhotoUseCase.Command> command =
        ArgumentCaptor.forClass(ReplaceSlidePhotoUseCase.Command.class);
    verify(replaceSlidePhoto).replace(command.capture());
    assertThat(command.getValue().requesterId()).isEqualTo(USER);
    assertThat(command.getValue().botId()).isEqualTo(BOT_ID);
    assertThat(command.getValue().postId()).isEqualTo(InstagramPostId.of("p_1"));
    assertThat(command.getValue().slideIndex()).isEqualTo(1);
    assertThat(command.getValue().bytes()).isEqualTo(png);
    assertThat(command.getValue().contentType()).isEqualTo("image/png");
  }

  @Test
  void a_slide_photo_upload_without_the_file_part_is_a_bad_request() throws Exception {
    mvc.perform(multipart("/api/bots/b_1/instagram-lab/posts/p_1/photo").with(csrf()))
        .andExpect(status().isBadRequest());
    verify(replaceSlidePhoto, never()).replace(any());
  }

  @Test
  void regenerating_a_slide_photo_forwards_the_slide_query() throws Exception {
    when(regenerateSlidePhoto.regenerate(any())).thenReturn(draftPostWithPhotoSlide());

    mvc.perform(post("/api/bots/b_1/instagram-lab/posts/p_1/photo/regenerate")
            .param("slide", "1").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("p_1"));

    ArgumentCaptor<RegenerateSlidePhotoUseCase.Command> command =
        ArgumentCaptor.forClass(RegenerateSlidePhotoUseCase.Command.class);
    verify(regenerateSlidePhoto).regenerate(command.capture());
    assertThat(command.getValue().requesterId()).isEqualTo(USER);
    assertThat(command.getValue().botId()).isEqualTo(BOT_ID);
    assertThat(command.getValue().postId()).isEqualTo(InstagramPostId.of("p_1"));
    assertThat(command.getValue().slideIndex()).isEqualTo(1);
  }

  @Test
  void regenerate_slide_photo_defaults_the_slide_query_param_to_zero() throws Exception {
    when(regenerateSlidePhoto.regenerate(any())).thenReturn(draftPostWithPhotoSlide());

    mvc.perform(post("/api/bots/b_1/instagram-lab/posts/p_1/photo/regenerate").with(csrf()))
        .andExpect(status().isOk());

    ArgumentCaptor<RegenerateSlidePhotoUseCase.Command> command =
        ArgumentCaptor.forClass(RegenerateSlidePhotoUseCase.Command.class);
    verify(regenerateSlidePhoto).regenerate(command.capture());
    assertThat(command.getValue().slideIndex()).isEqualTo(0);
  }

  @Test
  void regenerating_a_slide_design_forwards_the_path_pair_and_the_slide_query() throws Exception {
    when(regenerateSlideDesign.regenerate(any())).thenReturn(aiDraftPost());

    mvc.perform(post("/api/bots/b_1/instagram-lab/posts/p_1/design/regenerate")
            .param("slide", "1").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("p_1"));

    ArgumentCaptor<RegenerateSlideDesignUseCase.Command> command =
        ArgumentCaptor.forClass(RegenerateSlideDesignUseCase.Command.class);
    verify(regenerateSlideDesign).regenerate(command.capture());
    assertThat(command.getValue().requesterId()).isEqualTo(USER);
    assertThat(command.getValue().botId()).isEqualTo(BOT_ID);
    assertThat(command.getValue().postId()).isEqualTo(InstagramPostId.of("p_1"));
    assertThat(command.getValue().slideIndex()).isEqualTo(1);
  }

  @Test
  void regenerate_slide_design_defaults_the_slide_query_param_to_zero() throws Exception {
    when(regenerateSlideDesign.regenerate(any())).thenReturn(aiDraftPost());

    mvc.perform(post("/api/bots/b_1/instagram-lab/posts/p_1/design/regenerate").with(csrf()))
        .andExpect(status().isOk());

    ArgumentCaptor<RegenerateSlideDesignUseCase.Command> command =
        ArgumentCaptor.forClass(RegenerateSlideDesignUseCase.Command.class);
    verify(regenerateSlideDesign).regenerate(command.capture());
    assertThat(command.getValue().slideIndex()).isEqualTo(0);
  }

  /** A one-slide AI-designed post — {@code DesignMode.AI} — round-tripped through {@code
   *  PostResponse} so {@code $.designMode} can be asserted. */
  private static InstagramPost aiDraftPost() {
    return InstagramPost.rehydrate(
        InstagramPostId.of("p_1"), BOT_ID, "zinc-dark",
        List.of(new InstagramPost.Slide("ai-design",
            Map.of("headline", "Bravas", "design_brief", "bold poster"),
            "instagram-lab/b_1/p_1-s1-1.jpg", false)),
        "cap", List.of(), null, InstagramPostStatus.DRAFT, null, null, null, null, null, null,
        NOW, false, DesignMode.AI);
  }

  @Test
  void generate_captures_the_requested_design_mode() throws Exception {
    when(generatePost.generate(any())).thenReturn(aiDraftPost());

    mvc.perform(post("/api/bots/b_1/instagram-lab/generate").with(csrf())
            .contentType("application/json")
            .content("{\"designMode\":\"AI\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.designMode").value("AI"));

    ArgumentCaptor<GenerateInstagramPostUseCase.Command> command =
        ArgumentCaptor.forClass(GenerateInstagramPostUseCase.Command.class);
    verify(generatePost).generate(command.capture());
    assertThat(command.getValue().designMode()).isEqualTo(DesignMode.AI);
  }

  @Test
  void generate_defaults_design_mode_to_template() throws Exception {
    when(generatePost.generate(any())).thenReturn(draftPost("p_1", "b_1"));

    mvc.perform(post("/api/bots/b_1/instagram-lab/generate").with(csrf())
            .contentType("application/json")
            .content("{}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.designMode").value("TEMPLATE"));

    ArgumentCaptor<GenerateInstagramPostUseCase.Command> command =
        ArgumentCaptor.forClass(GenerateInstagramPostUseCase.Command.class);
    verify(generatePost).generate(command.capture());
    assertThat(command.getValue().designMode()).isEqualTo(DesignMode.TEMPLATE);
  }

  @Test
  void generate_refuses_an_unrecognized_design_mode() throws Exception {
    mvc.perform(post("/api/bots/b_1/instagram-lab/generate").with(csrf())
            .contentType("application/json")
            .content("{\"designMode\":\"BOGUS\"}"))
        .andExpect(status().isBadRequest());

    verify(generatePost, never()).generate(any());
  }

  @Test
  void hasPhoto_reports_false_for_a_slide_with_no_photo_key() throws Exception {
    when(generatePost.generate(any())).thenReturn(draftPost("p_1", "b_1"));

    mvc.perform(post("/api/bots/b_1/instagram-lab/generate").with(csrf())
            .contentType("application/json")
            .content("{}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.slides[0].hasPhoto").value(false));
  }

  /** Two slides: an untouched cover and a photo-template slide that already carries a photo, so
   *  the two {@code hasPhoto} values can be told apart in a response. */
  private static InstagramPost draftPostWithPhotoSlide() {
    return InstagramPost.draft(
        InstagramPostId.of("p_1"), BOT_ID, "signal-green",
        List.of(
            new InstagramPost.Slide("carousel-cover", Map.of("headline", "Guía"),
                "instagram-lab/b_1/p_1-s1-1.jpg", false),
            new InstagramPost.Slide("photo-menu",
                Map.of("headline", "Bravas", "image_brief", "smoky"),
                "instagram-lab/b_1/p_1-s2-2.jpg", false, "instagram-lab/b_1/p_1-p2-2.png")),
        "cap", List.of(), null, NOW);
  }

  @Test
  void preview_url_defaults_the_slide_query_param_to_zero() throws Exception {
    when(previewUrls.previewUrl(any())).thenReturn("https://bucket/signed");

    mvc.perform(get("/api/bots/b_1/instagram-lab/posts/p_1/preview-url"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.url").value("https://bucket/signed"));

    ArgumentCaptor<InstagramPostPreviewUrlUseCase.Command> command =
        ArgumentCaptor.forClass(InstagramPostPreviewUrlUseCase.Command.class);
    verify(previewUrls).previewUrl(command.capture());
    assertThat(command.getValue().requesterId()).isEqualTo(USER);
    assertThat(command.getValue().botId()).isEqualTo(BOT_ID);
    assertThat(command.getValue().postId()).isEqualTo(InstagramPostId.of("p_1"));
    assertThat(command.getValue().slideIndex()).isEqualTo(0);
  }

  @Test
  void preview_url_forwards_the_slide_query_param() throws Exception {
    when(previewUrls.previewUrl(any())).thenReturn("https://bucket/signed-k2");

    mvc.perform(get("/api/bots/b_1/instagram-lab/posts/p_1/preview-url").param("slide", "2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.url").value("https://bucket/signed-k2"));

    ArgumentCaptor<InstagramPostPreviewUrlUseCase.Command> command =
        ArgumentCaptor.forClass(InstagramPostPreviewUrlUseCase.Command.class);
    verify(previewUrls).previewUrl(command.capture());
    assertThat(command.getValue().slideIndex()).isEqualTo(2);
  }

  @Test
  void schedule_accepts_a_local_datetime_and_a_zone() throws Exception {
    InstagramPost scheduled = draftPost("p_1", "b_1");
    scheduled.schedule(Instant.parse("2026-08-26T07:00:00Z"), "Europe/Madrid", NOW);
    when(schedulePost.schedule(any())).thenReturn(scheduled);

    mvc.perform(post("/api/bots/b_1/instagram-lab/posts/p_1/schedule").with(csrf())
            .contentType("application/json")
            .content("{\"localDateTime\":\"2026-08-26T09:00:00\",\"timezone\":\"Europe/Madrid\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("SCHEDULED"))
        .andExpect(jsonPath("$.scheduledTimezone").value("Europe/Madrid"));

    ArgumentCaptor<ScheduleInstagramPostUseCase.Command> captor =
        ArgumentCaptor.forClass(ScheduleInstagramPostUseCase.Command.class);
    org.mockito.Mockito.verify(schedulePost).schedule(captor.capture());
    ScheduleInstagramPostUseCase.Command command = captor.getValue();
    assertThat(command.botId()).isEqualTo(BOT_ID);
    assertThat(command.postId()).isEqualTo(InstagramPostId.of("p_1"));
    assertThat(command.localDateTime()).isEqualTo(java.time.LocalDateTime.parse("2026-08-26T09:00:00"));
    assertThat(command.timezone()).isEqualTo("Europe/Madrid");
  }

  @Test
  void a_post_belonging_to_another_bot_is_rejected() throws Exception {
    // The service is the one that owns the mismatched-pair check; here we prove the controller
    // (a) actually forwards both path values into the command so that check can run, and
    // (b) does not swallow the resulting exception into a false-success response.
    when(editPost.edit(any())).thenThrow(new IllegalArgumentException(
        "Instagram post p_other does not belong to bot b_1"));

    mvc.perform(patch("/api/bots/b_1/instagram-lab/posts/p_other").with(csrf())
            .contentType("application/json")
            .content("{\"palette\":\"signal-green\","
                + "\"slides\":[{\"templateKey\":\"offer-card\","
                + "\"fields\":{\"headline\":\"Hola\",\"body\":\"Texto\"},\"sourceIndex\":0}],"
                + "\"caption\":\"c\",\"hashtags\":[]}"))
        .andExpect(status().isBadRequest());

    ArgumentCaptor<EditInstagramPostUseCase.Command> captor =
        ArgumentCaptor.forClass(EditInstagramPostUseCase.Command.class);
    org.mockito.Mockito.verify(editPost).edit(captor.capture());
    assertThat(captor.getValue().botId()).isEqualTo(BOT_ID);
    assertThat(captor.getValue().postId()).isEqualTo(InstagramPostId.of("p_other"));
  }

  @Test
  void templates_endpoint_exposes_the_field_limits() throws Exception {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));
    when(users.findById(USER)).thenReturn(Optional.of(userWithPlan(AccountPlan.FREE)));
    when(posts.countCreatedByOwnerSince(any(), any())).thenReturn(0);

    mvc.perform(get("/api/bots/b_1/instagram-lab/templates"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.templates[0].key").value("offer-card"))
        .andExpect(jsonPath("$.templates[0].fields[0].name").value("headline"))
        .andExpect(jsonPath("$.templates[0].fields[0].maxChars").value(42));
  }

  /** The Lab needs to know on load whether rendering is switched on, so it can disable Generate
   *  and Re-render with an explanation rather than letting the owner click into a 409. The test
   *  slice leaves expressai.features.instagram-lab-enabled at its default, which is off. */
  @Test
  void templates_endpoint_reports_whether_rendering_is_switched_on() throws Exception {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));
    when(users.findById(USER)).thenReturn(Optional.of(userWithPlan(AccountPlan.FREE)));
    when(posts.countCreatedByOwnerSince(any(), any())).thenReturn(0);

    mvc.perform(get("/api/bots/b_1/instagram-lab/templates"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.renderingEnabled").value(false));
  }

  /** The response now carries account data (the owner's plan-derived quota and this month's
   *  usage), so the template contract is scoped per bot: STARTER's shipped default quota is 60,
   *  and an unlimited plan (CUSTOM) reports {@code null} rather than a number. */
  @Test
  void contractCarriesQuotaAndUsage() throws Exception {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));
    when(users.findById(USER)).thenReturn(Optional.of(userWithPlan(AccountPlan.STARTER)));
    when(posts.countCreatedByOwnerSince(any(), any())).thenReturn(7);

    mvc.perform(get("/api/bots/b_1/instagram-lab/templates"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.monthlyQuota").value(60))
        .andExpect(jsonPath("$.generationsUsedThisMonth").value(7));

    when(users.findById(USER)).thenReturn(Optional.of(userWithPlan(AccountPlan.CUSTOM)));

    mvc.perform(get("/api/bots/b_1/instagram-lab/templates"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.monthlyQuota").value(org.hamcrest.Matchers.nullValue()));
  }

  @Test
  void templatesEndpointNowRequiresOwnership() throws Exception {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botOwnedBySomeoneElse()));

    mvc.perform(get("/api/bots/b_1/instagram-lab/templates"))
        .andExpect(status().isForbidden());

    verify(posts, never()).countCreatedByOwnerSince(any(), any());
  }

  @Test
  void the_grid_endpoint_returns_cells_without_exposing_the_instagram_token() throws Exception {
    // Weaker than it reads: ListInstagramGridUseCase is fully mocked here, so the token never
    // had a path to the controller regardless of what this test asserts. The real guarantee is
    // structural (GridCellResponse has no token field) plus ListInstagramGridServiceTest's
    // verifyNoInteractions(posts, storage) on the real-media path.
    when(recentGrid.list(any())).thenReturn(List.of(
        new GridCell("https://cdn.test/a.jpg", Instant.parse("2026-08-20T10:00:00Z")),
        new GridCell("https://cdn.test/b.jpg", Instant.parse("2026-08-19T10:00:00Z"))));

    MvcResult result = mvc.perform(get("/api/bots/b_1/instagram-lab/grid"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].imageUrl").value("https://cdn.test/a.jpg"))
        .andExpect(jsonPath("$[1].imageUrl").value("https://cdn.test/b.jpg"))
        .andReturn();

    String body = result.getResponse().getContentAsString();
    assertThat(body).doesNotContain("the-token");
    assertThat(body).doesNotContain("accessToken");
  }

  @Test
  void delete_forwards_the_path_pair_and_returns_no_content() throws Exception {
    // The actual owner/capability/pair guard now lives in DeleteInstagramPostService
    // (DeleteInstagramPostServiceTest) — this test only proves the controller wires the DELETE
    // mapping and forwards both path values into the command rather than swallowing either.
    mvc.perform(delete("/api/bots/b_1/instagram-lab/posts/p_1").with(csrf()))
        .andExpect(status().isNoContent());

    ArgumentCaptor<DeleteInstagramPostUseCase.Command> captor =
        ArgumentCaptor.forClass(DeleteInstagramPostUseCase.Command.class);
    verify(deletePost).delete(captor.capture());
    assertThat(captor.getValue().botId()).isEqualTo(BOT_ID);
    assertThat(captor.getValue().postId()).isEqualTo(InstagramPostId.of("p_1"));
  }

  @Test
  void retry_generate_forwards_the_path_pair_and_returns_the_generating_row() throws Exception {
    // The actual FAILED/empty-slides eligibility guard now lives in
    // RetryInstagramGenerationService (RetryInstagramGenerationServiceTest) — this test only
    // proves the controller wires the POST mapping and forwards both path values into the
    // command rather than swallowing either.
    InstagramPost generating = InstagramPost.generating(
        InstagramPostId.of("p_1"), BOT_ID, "nota", false, DesignMode.TEMPLATE, NOW);
    when(retryGeneration.retry(any())).thenReturn(generating);

    mvc.perform(post("/api/bots/b_1/instagram-lab/posts/p_1/retry-generate").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("p_1"))
        .andExpect(jsonPath("$.status").value("GENERATING"));

    ArgumentCaptor<RetryInstagramGenerationUseCase.Command> captor =
        ArgumentCaptor.forClass(RetryInstagramGenerationUseCase.Command.class);
    verify(retryGeneration).retry(captor.capture());
    assertThat(captor.getValue().requesterId()).isEqualTo(USER);
    assertThat(captor.getValue().botId()).isEqualTo(BOT_ID);
    assertThat(captor.getValue().postId()).isEqualTo(InstagramPostId.of("p_1"));
  }

  @Test
  void retry_generate_on_a_failed_row_with_slides_is_refused() throws Exception {
    when(retryGeneration.retry(any())).thenThrow(new IllegalStateException(
        "this post already has creative from a previous attempt — use Publish to retry "
            + "publishing, not Retry"));

    mvc.perform(post("/api/bots/b_1/instagram-lab/posts/p_1/retry-generate").with(csrf()))
        .andExpect(status().isConflict());
  }

  @Test
  void list_returns_the_bots_posts_as_json() throws Exception {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));
    when(posts.findByBotId(eq(BOT_ID), anyInt())).thenReturn(List.of(draftPost("p_1", "b_1")));

    mvc.perform(get("/api/bots/b_1/instagram-lab/posts"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value("p_1"))
        .andExpect(jsonPath("$[0].status").value("DRAFT"));
  }

  @Test
  void list_is_refused_when_the_bot_is_not_owned_by_the_requester() throws Exception {
    // Proves the controller's ownership guard is actually reached before the post list is
    // fetched, not just that the endpoint returns something plausible.
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botOwnedBySomeoneElse()));

    mvc.perform(get("/api/bots/b_1/instagram-lab/posts"))
        .andExpect(status().isForbidden());

    verify(posts, never()).findByBotId(any(), anyInt());
  }

  @Test
  void postResponsesCarrySlides() throws Exception {
    InstagramPost post = InstagramPost.draft(
        InstagramPostId.of("p_1"), BOT_ID, "signal-green",
        List.of(
            new InstagramPost.Slide("carousel-cover", Map.of("headline", "h"),
                "instagram-lab/b_1/p_1-1.jpg", false),
            new InstagramPost.Slide("carousel-item", Map.of("body", "b"),
                "instagram-lab/b_1/p_1-2.jpg", true)),
        "Hoy toca postre.", List.of("#benicassim"), "make it pop", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));
    when(posts.findByBotId(eq(BOT_ID), anyInt())).thenReturn(List.of(post));

    mvc.perform(get("/api/bots/b_1/instagram-lab/posts"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].slides[0].templateKey").value("carousel-cover"))
        .andExpect(jsonPath("$[0].slides[1].customImage").value(true))
        .andExpect(jsonPath("$[0].palette").value("signal-green"))
        .andExpect(jsonPath("$[0].templateKey").doesNotExist());
  }

  @Test
  void generateAcceptsTheCarouselFlag() throws Exception {
    when(generatePost.generate(any())).thenReturn(draftPost("p_1", "b_1"));

    mvc.perform(post("/api/bots/b_1/instagram-lab/generate").with(csrf())
            .contentType("application/json")
            .content("{\"ownerNote\":\"guía\",\"carousel\":true}"))
        .andExpect(status().isOk());

    mvc.perform(post("/api/bots/b_1/instagram-lab/generate").with(csrf())
            .contentType("application/json")
            .content("{\"ownerNote\":\"guía\"}"))
        .andExpect(status().isOk());

    ArgumentCaptor<GenerateInstagramPostUseCase.Command> captor =
        ArgumentCaptor.forClass(GenerateInstagramPostUseCase.Command.class);
    verify(generatePost, org.mockito.Mockito.times(2)).generate(captor.capture());
    assertThat(captor.getAllValues().get(0).carousel()).isTrue();
    assertThat(captor.getAllValues().get(1).carousel()).isFalse();
  }

  @Test
  void editAcceptsTheSlideList() throws Exception {
    when(editPost.edit(any())).thenReturn(draftPost("p_1", "b_1"));

    // 3 slides: two kept slides pointing at their origin (sourceIndex 0 and 1, in order) plus a
    // brand-new slide with no origin (sourceIndex null) — proves the controller forwards the
    // whole deck, in order, with each slide's own templateKey/fields/sourceIndex intact rather
    // than collapsing to (or only proving) the single-slide shape the removed shim produced.
    mvc.perform(patch("/api/bots/b_1/instagram-lab/posts/p_1").with(csrf())
            .contentType("application/json")
            .content("{\"palette\":\"zinc-dark\",\"slides\":["
                + "{\"templateKey\":\"carousel-cover\",\"fields\":{\"headline\":\"h\"},"
                + "\"sourceIndex\":0},"
                + "{\"templateKey\":\"carousel-item\",\"fields\":{\"headline\":\"i\",\"body\":\"b\"},"
                + "\"sourceIndex\":1},"
                + "{\"templateKey\":\"carousel-cta\",\"fields\":{\"headline\":\"cta\"},"
                + "\"sourceIndex\":null}"
                + "],\"caption\":\"c\",\"hashtags\":[]}"))
        .andExpect(status().isOk());

    ArgumentCaptor<EditInstagramPostUseCase.Command> captor =
        ArgumentCaptor.forClass(EditInstagramPostUseCase.Command.class);
    verify(editPost).edit(captor.capture());
    List<EditInstagramPostUseCase.SlideEdit> slides = captor.getValue().slides();
    assertThat(slides).hasSize(3);
    assertThat(slides.get(0).templateKey()).isEqualTo("carousel-cover");
    assertThat(slides.get(0).fields()).isEqualTo(Map.of("headline", "h"));
    assertThat(slides.get(0).sourceIndex()).isEqualTo(0);
    assertThat(slides.get(1).templateKey()).isEqualTo("carousel-item");
    assertThat(slides.get(1).fields()).isEqualTo(Map.of("headline", "i", "body", "b"));
    assertThat(slides.get(1).sourceIndex()).isEqualTo(1);
    assertThat(slides.get(2).templateKey()).isEqualTo("carousel-cta");
    assertThat(slides.get(2).fields()).isEqualTo(Map.of("headline", "cta"));
    assertThat(slides.get(2).sourceIndex()).isNull();
  }

  @Test
  void editRejectsASlideWithABlankTemplateKey() throws Exception {
    // @Valid on EditRequest.slides must cascade into each SlideEditRequest so a blank
    // templateKey is caught here as a clean 400, rather than falling through to the use case
    // and failing deeper in the stack (or worse, succeeding on a nonsense value).
    mvc.perform(patch("/api/bots/b_1/instagram-lab/posts/p_1").with(csrf())
            .contentType("application/json")
            .content("{\"palette\":\"zinc-dark\",\"slides\":[{\"templateKey\":\"\","
                + "\"fields\":{\"headline\":\"h\"},\"sourceIndex\":0}],\"caption\":\"c\","
                + "\"hashtags\":[]}"))
        .andExpect(status().isBadRequest());

    verify(editPost, never()).edit(any());
  }

  @Test
  void templatesEndpointListsBothFamilies() throws Exception {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));
    when(users.findById(USER)).thenReturn(Optional.of(userWithPlan(AccountPlan.FREE)));
    when(posts.countCreatedByOwnerSince(any(), any())).thenReturn(0);

    mvc.perform(get("/api/bots/b_1/instagram-lab/templates"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.templates[*].key").value(org.hamcrest.Matchers.hasItem("offer-card")))
        .andExpect(jsonPath("$.carouselTemplates[*].key")
            .value(org.hamcrest.Matchers.hasItem("carousel-item")));
  }

  /** A fresh generation no longer offers the photo templates — the model composes a
   *  photo-bearing slide as an AI design instead — but they still ride the contract marked
   *  {@code retired}, because it is the only channel their field limits travel on and a post
   *  saved on one is still editable. What must hold is that nothing *offered* is a photo
   *  template: the dashboard builds its pickers from the non-retired entries. */
  @Test
  void templatesEndpointOffersNoPhotoTemplateButStillCarriesThemAsRetired() throws Exception {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));
    when(users.findById(USER)).thenReturn(Optional.of(userWithPlan(AccountPlan.FREE)));
    when(posts.countCreatedByOwnerSince(any(), any())).thenReturn(0);

    mvc.perform(get("/api/bots/b_1/instagram-lab/templates"))
        .andExpect(status().isOk())
        // Offered: every non-retired entry, and not one of them is a photo artboard.
        .andExpect(jsonPath("$.templates[?(@.retired == false)].key")
            .value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("photo-card"))))
        .andExpect(jsonPath("$.templates[?(@.retired == false)].key")
            .value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("photo-menu"))))
        .andExpect(jsonPath("$.templates[?(@.retired == false)].key")
            .value(org.hamcrest.Matchers.hasItem("offer-card")))
        .andExpect(jsonPath("$.carouselTemplates[?(@.retired == false)].key")
            .value(org.hamcrest.Matchers.not(
                org.hamcrest.Matchers.hasItem("carousel-photo-item"))))
        // Carried anyway, with the field limits a legacy post's editor needs.
        .andExpect(jsonPath("$.templates[?(@.retired == true)].key")
            .value(org.hamcrest.Matchers.hasItem("photo-card")))
        .andExpect(jsonPath("$.templates[?(@.retired == true)].key")
            .value(org.hamcrest.Matchers.hasItem("photo-menu")))
        .andExpect(jsonPath("$.carouselTemplates[?(@.retired == true)].key")
            .value(org.hamcrest.Matchers.hasItem("carousel-photo-item")))
        .andExpect(jsonPath(
            "$.templates[?(@.key == 'photo-card')].fields[*].name")
            .value(org.hamcrest.Matchers.hasItem("image_brief")));
  }

  /** The AI pseudo-template is not an artboard anyone may pick, so it is on neither family list —
   *  retired or not. The dashboard mirrors its limits locally instead. */
  @Test
  void templatesEndpointNeverOffersTheAiDesignPseudoTemplate() throws Exception {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));
    when(users.findById(USER)).thenReturn(Optional.of(userWithPlan(AccountPlan.FREE)));
    when(posts.countCreatedByOwnerSince(any(), any())).thenReturn(0);

    mvc.perform(get("/api/bots/b_1/instagram-lab/templates"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.templates[*].key")
            .value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("ai-design"))))
        .andExpect(jsonPath("$.carouselTemplates[*].key")
            .value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("ai-design"))));
  }
}
