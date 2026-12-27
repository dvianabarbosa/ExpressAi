package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.CreateMessageTemplateUseCase;
import com.expressai.application.port.in.CreateMessageTemplateUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.CreateTemplateCommand;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateCategory;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CreateMessageTemplateServiceTest {

  private static final Instant NOW = Instant.parse("2026-05-31T12:00:00Z");
  private static final UserId OWNER = UserId.of("owner-1");
  private static final BotId BOT_ID = BotId.of("bot-1");

  @Mock private BotRepository bots;
  @Mock private WhatsappTemplateGateway templates;
  @Mock private com.expressai.application.port.out.TemplateButtonActionRepository buttonActions;
  @Mock private com.expressai.application.port.out.TemplateHeaderImageRepository headerImages;
  @Mock private com.expressai.application.port.out.BotDocumentStorageGateway storage;

  private CreateMessageTemplateUseCase service;

  @BeforeEach
  void setUp() {
    service = new CreateMessageTemplateService(
        bots, templates, buttonActions, headerImages, storage);
  }

  private Bot botWithWaba() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "Personality", NOW.minusSeconds(86400));
    bot.setWhatsappBusinessAccountId("WABA_1", NOW.minusSeconds(86400));
    return bot;
  }

  private Bot botWithoutWaba() {
    return Bot.create(BOT_ID, OWNER, "Bot", "Personality", NOW.minusSeconds(86400));
  }

  private Command command(String name) {
    return new Command(OWNER, BOT_ID, name, "es_ES", TemplateCategory.MARKETING,
        "Hola {{1}}, gracias", "Menú", "STOP", java.util.List.of("María"));
  }

  @Test
  void rejects_whenBotNotFound() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.create(command("daily_menu_reminder")))
        .isInstanceOf(BotNotFoundException.class);
    verify(templates, never()).createTemplate(any());
  }

  @Test
  void rejects_whenRequesterNotOwner() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));

    assertThatThrownBy(() -> service.create(new Command(
        UserId.of("intruder"), BOT_ID, "daily_menu_reminder", "es_ES",
        TemplateCategory.MARKETING, "Hola", null, null, java.util.List.of())))
        .isInstanceOf(BotOwnershipException.class);
    verify(templates, never()).createTemplate(any());
  }

  @Test
  void rejects_whenBotHasNoWabaId() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithoutWaba()));

    assertThatThrownBy(() -> service.create(command("daily_menu_reminder")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("WhatsApp Business Account ID");
    verify(templates, never()).createTemplate(any());
  }

  @Test
  void rejects_whenNameNotLowercaseUnderscore() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));

    assertThatThrownBy(() -> service.create(command("Daily Menu")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("lowercase");
    verify(templates, never()).createTemplate(any());
  }

  @Test
  void rejects_whenVariableAtStartOfBody() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));

    Command startsWithVar = new Command(OWNER, BOT_ID, "starts_var", "es_ES",
        TemplateCategory.UTILITY, "{{1}} hola", null, null, java.util.List.of("María"));
    assertThatThrownBy(() -> service.create(startsWithVar))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("start or end");
    verify(templates, never()).createTemplate(any());
  }

  @Test
  void rejects_whenVariableAtEndOfBody_evenWithTrailingPunctuation() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));

    Command endsWithVar = new Command(OWNER, BOT_ID, "ends_var", "es_ES",
        TemplateCategory.UTILITY, "hola {{1}}.", null, null, java.util.List.of("María"));
    assertThatThrownBy(() -> service.create(endsWithVar))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("start or end");
    verify(templates, never()).createTemplate(any());
  }

  @Test
  void rejects_whenBodyVariableHasNoExample() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));

    Command noExample = new Command(OWNER, BOT_ID, "with_var", "es_ES",
        TemplateCategory.UTILITY, "Hola {{1}}, hoy {{2}} disponible", null, null, java.util.List.of("María"));
    assertThatThrownBy(() -> service.create(noExample))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("example");
    verify(templates, never()).createTemplate(any());
  }

  @Test
  void passesBodyExamplesForVariables() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(templates.createTemplate(any())).thenReturn(
        new TemplateSummary("id-2", "with_var", "PENDING", "UTILITY", "es_ES"));

    service.create(new Command(OWNER, BOT_ID, "with_var", "es_ES",
        TemplateCategory.UTILITY, "Hola {{1}}, hoy {{2}} disponible", null, null,
        java.util.List.of("María", "paella")));

    ArgumentCaptor<CreateTemplateCommand> captor =
        ArgumentCaptor.forClass(CreateTemplateCommand.class);
    verify(templates).createTemplate(captor.capture());
    var body = captor.getValue().components().stream()
        .filter(c -> c.type().equals("BODY")).findFirst().orElseThrow();
    assertThat(body.example()).containsExactly("María", "paella");
  }

  @Test
  void createsTemplateWithHeaderBodyFooterInOrder() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(templates.createTemplate(any())).thenReturn(
        new TemplateSummary("id-1", "daily_menu_reminder", "PENDING", "MARKETING", "es_ES"));

    TemplateSummary result = service.create(command("daily_menu_reminder"));

    assertThat(result.status()).isEqualTo("PENDING");
    ArgumentCaptor<CreateTemplateCommand> captor =
        ArgumentCaptor.forClass(CreateTemplateCommand.class);
    verify(templates).createTemplate(captor.capture());
    CreateTemplateCommand sent = captor.getValue();
    assertThat(sent.wabaId()).isEqualTo("WABA_1");
    assertThat(sent.name()).isEqualTo("daily_menu_reminder");
    assertThat(sent.category()).isEqualTo(TemplateCategory.MARKETING);
    assertThat(sent.components()).extracting(c -> c.type())
        .containsExactly("HEADER", "BODY", "FOOTER");
  }

  @Test
  void passesQuickReplyButtonsThrough() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(templates.createTemplate(any())).thenReturn(
        new TemplateSummary("id-3", "batch_preorder_daily", "PENDING", "MARKETING", "es_ES"));

    service.create(new Command(OWNER, BOT_ID, "batch_preorder_daily", "es_ES",
        TemplateCategory.MARKETING, "Hoy hay {{1}}, te apuntas?", null, null,
        java.util.List.of("Strogonoff"),
        java.util.List.of("Pedir 1 ración", "Pedir 2 raciones"), java.util.List.of()));

    ArgumentCaptor<CreateTemplateCommand> captor =
        ArgumentCaptor.forClass(CreateTemplateCommand.class);
    verify(templates).createTemplate(captor.capture());
    assertThat(captor.getValue().quickReplyButtons())
        .containsExactly("Pedir 1 ración", "Pedir 2 raciones");
  }

  @Test
  void persistsButtonActionBindings() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(templates.createTemplate(any())).thenReturn(
        new TemplateSummary("id-9", "batch", "PENDING", "MARKETING", "es_ES"));

    service.create(new Command(OWNER, BOT_ID, "batch", "es_ES",
        TemplateCategory.MARKETING, "Hoy hay {{1}} disponible", null, null, java.util.List.of("paella"),
        java.util.List.of("Pedir 1", "Otra cantidad"),
        java.util.List.of(
            new com.expressai.application.port.in.ButtonActionInput(
                com.expressai.domain.enums.ButtonActionType.PLEDGE, 1),
            new com.expressai.application.port.in.ButtonActionInput(
                com.expressai.domain.enums.ButtonActionType.ASK_QUANTITY, null))));

    ArgumentCaptor<java.util.List<com.expressai.domain.entity.TemplateButtonAction>> cap =
        ArgumentCaptor.forClass(java.util.List.class);
    verify(buttonActions).replaceForTemplate(eq(BOT_ID), eq("batch"), cap.capture());
    assertThat(cap.getValue()).hasSize(2);
    assertThat(cap.getValue().get(0).type())
        .isEqualTo(com.expressai.domain.enums.ButtonActionType.PLEDGE);
    assertThat(cap.getValue().get(1).buttonIndex()).isEqualTo(1);
  }

  @Test
  void imageHeader_uploadsHandleAndPersistsBinding() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    byte[] bytes = new byte[] {1, 2, 3};
    when(storage.download("bot-1/template-headers/img.jpg")).thenReturn(bytes);
    when(templates.uploadHeaderImage(bytes, "image/jpeg")).thenReturn("h:HANDLE");
    when(templates.createTemplate(any())).thenReturn(
        new TemplateSummary("id-7", "promo_img", "PENDING", "MARKETING", "es_ES"));

    service.create(new Command(OWNER, BOT_ID, "promo_img", "es_ES",
        TemplateCategory.MARKETING, "Mira el menú de hoy", null, null, java.util.List.of(),
        java.util.List.of(), java.util.List.of(), "bot-1/template-headers/img.jpg"));

    ArgumentCaptor<CreateTemplateCommand> captor =
        ArgumentCaptor.forClass(CreateTemplateCommand.class);
    verify(templates).createTemplate(captor.capture());
    var header = captor.getValue().components().stream()
        .filter(c -> c.type().equals("HEADER")).findFirst().orElseThrow();
    assertThat(header.format()).isEqualTo("IMAGE");
    assertThat(header.example()).containsExactly("h:HANDLE");

    ArgumentCaptor<com.expressai.domain.entity.TemplateHeaderImage> binding =
        ArgumentCaptor.forClass(com.expressai.domain.entity.TemplateHeaderImage.class);
    verify(headerImages).put(binding.capture());
    assertThat(binding.getValue().templateName()).isEqualTo("promo_img");
    assertThat(binding.getValue().storageKey()).isEqualTo("bot-1/template-headers/img.jpg");
    assertThat(binding.getValue().mimeType()).isEqualTo("image/jpeg");
  }

  @Test
  void textOnlyCreate_dropsStaleHeaderImageBinding() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(templates.createTemplate(any())).thenReturn(
        new TemplateSummary("id-8", "daily_menu_reminder", "PENDING", "MARKETING", "es_ES"));

    service.create(command("daily_menu_reminder"));

    verify(headerImages).deleteByBotIdAndTemplateName(BOT_ID, "daily_menu_reminder");
    verify(templates, never()).uploadHeaderImage(any(), any());
  }

  @Test
  void rejects_whenBothHeaderTextAndHeaderImage() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(storage.download("bot-1/template-headers/img.png")).thenReturn(new byte[] {1});
    when(templates.uploadHeaderImage(any(), any())).thenReturn("h:HANDLE");

    assertThatThrownBy(() -> service.create(new Command(OWNER, BOT_ID, "both_headers", "es_ES",
        TemplateCategory.MARKETING, "Body text here", "Título", null, java.util.List.of(),
        java.util.List.of(), java.util.List.of(), "bot-1/template-headers/img.png")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("text or an image");
    verify(templates, never()).createTemplate(any());
  }

  @Test
  void rejectsMoreThanThreeButtons() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));

    assertThatThrownBy(() -> service.create(new Command(OWNER, BOT_ID, "too_many", "es_ES",
        TemplateCategory.MARKETING, "Body text here", null, null, java.util.List.of(),
        java.util.List.of("a", "b", "c", "d"), java.util.List.of())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("at most 3");
    verify(templates, never()).createTemplate(any());
  }

  // ---- Authentication (one-time-code) templates ---------------------------------------

  private Command authentication(String language, Integer minutes, String label, Boolean security) {
    return new Command(OWNER, BOT_ID, "fl_login_code", language, TemplateCategory.AUTHENTICATION,
        null, null, null, java.util.List.of(), java.util.List.of(), java.util.List.of(), null,
        minutes, label, security);
  }

  private CreateTemplateCommand createAuthentication(Command command) {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(templates.createTemplate(any())).thenReturn(
        new TemplateSummary("1", "fl_login_code", "PENDING", "AUTHENTICATION", "es_ES"));
    service.create(command);
    ArgumentCaptor<CreateTemplateCommand> captor = ArgumentCaptor.forClass(CreateTemplateCommand.class);
    verify(templates).createTemplate(captor.capture());
    return captor.getValue();
  }

  @Test
  void authentication_usesMetasDefaultsWhenNothingIsChosen() {
    CreateTemplateCommand sent = createAuthentication(authentication("es_ES", null, null, null));

    assertThat(sent.category()).isEqualTo(TemplateCategory.AUTHENTICATION);
    assertThat(sent.components()).isEmpty();
    assertThat(sent.quickReplyButtons()).isEmpty();
    assertThat(sent.authentication())
        .isEqualTo(new WhatsappTemplateGateway.Authentication(10, true, "Copiar código"));
  }

  @Test
  void authentication_takesTheChosenValidityLabelAndSecurityRecommendation() {
    CreateTemplateCommand sent = createAuthentication(authentication("es_ES", 5, " Copiar ", false));

    assertThat(sent.authentication())
        .isEqualTo(new WhatsappTemplateGateway.Authentication(5, false, "Copiar"));
  }

  @Test
  void authentication_defaultsTheButtonLabelToTheTemplateLanguage() {
    CreateTemplateCommand sent = createAuthentication(authentication("en_US", null, null, null));

    assertThat(sent.authentication().buttonText()).isEqualTo("Copy code");
  }

  @Test
  void authentication_bindsNoButtonActionsAndDropsAStaleHeaderImage() {
    createAuthentication(authentication("es_ES", null, null, null));

    verify(buttonActions).replaceForTemplate(eq(BOT_ID), eq("fl_login_code"), eq(java.util.List.of()));
    verify(headerImages).deleteByBotIdAndTemplateName(BOT_ID, "fl_login_code");
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(ints = {0, -1, 91, 1000})
  void authentication_rejectsAValidityOutsideOneToNinetyMinutes(int minutes) {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));

    assertThatThrownBy(() -> service.create(authentication("es_ES", minutes, null, null)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("between 1 and 90");
    verify(templates, never()).createTemplate(any());
  }

  @Test
  void authentication_acceptsTheBoundaryValidities() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(templates.createTemplate(any())).thenReturn(
        new TemplateSummary("1", "fl_login_code", "PENDING", "AUTHENTICATION", "es_ES"));

    service.create(authentication("es_ES", 1, null, null));
    service.create(authentication("es_ES", 90, null, null));

    verify(templates, org.mockito.Mockito.times(2)).createTemplate(any());
  }

  @Test
  void authentication_rejectsAButtonLabelOverMetasLimit() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));

    assertThatThrownBy(() -> service.create(authentication("es_ES", null, "x".repeat(26), null)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("at most 25");
    verify(templates, never()).createTemplate(any());
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"body", "header", "footer", "image", "button"})
  void authentication_rejectsFieldsMetaFixesItself(String field) {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    Command command = new Command(OWNER, BOT_ID, "fl_login_code", "es_ES", TemplateCategory.AUTHENTICATION,
        field.equals("body") ? "Tu código {{1}}" : null,
        field.equals("header") ? "Código" : null,
        field.equals("footer") ? "Pie" : null,
        java.util.List.of(),
        field.equals("button") ? java.util.List.of("Aceptar") : java.util.List.of(),
        java.util.List.of(),
        field.equals("image") ? "key.png" : null,
        null, null, null);

    assertThatThrownBy(() -> service.create(command))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("fixed body");
    verify(templates, never()).createTemplate(any());
  }

  @Test
  void authentication_stillRequiresTheBotsOwner() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    Command intruder = new Command(UserId.of("intruder"), BOT_ID, "fl_login_code", "es_ES",
        TemplateCategory.AUTHENTICATION, null, null, null, java.util.List.of(), java.util.List.of(),
        java.util.List.of(), null, null, null, null);

    assertThatThrownBy(() -> service.create(intruder)).isInstanceOf(BotOwnershipException.class);
    verify(templates, never()).createTemplate(any());
  }

  @Test
  void authentication_validatesTheNameLikeAnyTemplate() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    Command bad = new Command(OWNER, BOT_ID, "Login Code", "es_ES", TemplateCategory.AUTHENTICATION,
        null, null, null, java.util.List.of(), java.util.List.of(), java.util.List.of(), null, null, null, null);

    assertThatThrownBy(() -> service.create(bad)).isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("lowercase");
  }

  @Test
  void aNonAuthenticationTemplateStillNeedsABody() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    Command noBody = new Command(OWNER, BOT_ID, "promo", "es_ES", TemplateCategory.UTILITY,
        null, null, null, java.util.List.of());

    assertThatThrownBy(() -> service.create(noBody)).isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("body text is required");
    verify(templates, never()).createTemplate(any());
  }

  @Test
  void refusesAPictureStagedForAnotherBot() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    for (String key : java.util.List.of("bot-2/template-headers/a.png",
        "prod/bot-2/template-headers/a.png", "xbot-1/template-headers/a.png",
        "bot-1/template-headers/../../bot-2/template-headers/a.png",
        "bot-1/template-headers/x/a.png", "bot-1/documents/a.png", "a.png")) {
      assertThatThrownBy(() -> service.create(new Command(OWNER, BOT_ID, "promo", "es_ES",
          TemplateCategory.MARKETING, "Cuerpo", null, null, java.util.List.of(),
          java.util.List.of(), java.util.List.of(), key)))
          .as(key).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("header image");
    }
    org.mockito.Mockito.verifyNoInteractions(storage);
    verify(templates, never()).createTemplate(any());
  }

  @Test
  void onlyTheBotsOwnStoredPictureIsServed() {
    var reader = new GetTemplateHeaderImageService(bots, headerImages, storage);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(headerImages.findByBotIdAndTemplateName(BOT_ID, "promo")).thenReturn(
        Optional.of(new com.expressai.domain.entity.TemplateHeaderImage(
            BOT_ID, "promo", "prod/bot-2/template-headers/a.png", "image/png")),
        Optional.of(new com.expressai.domain.entity.TemplateHeaderImage(
            BOT_ID, "promo", "prod/bot-1/template-headers/a.png", "image/png")));
    when(storage.download("prod/bot-1/template-headers/a.png")).thenReturn(new byte[] {1});
    assertThat(reader.get(OWNER, BOT_ID, "promo")).isEmpty();
    assertThat(reader.get(OWNER, BOT_ID, "promo")).isPresent();
  }

  @Test
  void anOldRowPointingAtAnotherBotsPictureIsNeitherSentNorDeleted() {
    var whatsapp = org.mockito.Mockito.mock(com.expressai.application.port.out.WhatsappGateway.class);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(headerImages.findByBotIdAndTemplateName(BOT_ID, "promo")).thenReturn(
        Optional.of(new com.expressai.domain.entity.TemplateHeaderImage(
            BOT_ID, "promo", "bot-2/template-headers/a.png", "image/png")));
    assertThat(new TemplateHeaderImageMediaUploader(headerImages, storage, whatsapp)
        .uploadFor(BOT_ID, "PNID_1", "promo")).isEmpty();
    new DeleteMessageTemplateService(bots, templates, headerImages, storage)
        .delete(OWNER, BOT_ID, "promo");
    verify(headerImages).deleteByBotIdAndTemplateName(BOT_ID, "promo");
    org.mockito.Mockito.verifyNoInteractions(storage, whatsapp);
  }
}
