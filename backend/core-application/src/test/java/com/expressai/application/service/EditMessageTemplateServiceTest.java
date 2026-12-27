package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.EditMessageTemplateUseCase;
import com.expressai.application.port.in.EditMessageTemplateUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.EditTemplateCommand;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateCategory;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EditMessageTemplateServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-04T12:00:00Z");
  private static final UserId OWNER = UserId.of("owner-1");
  private static final BotId BOT_ID = BotId.of("bot-1");

  @Mock private BotRepository bots;
  @Mock private WhatsappTemplateGateway templates;
  @Mock private com.expressai.application.port.out.TemplateButtonActionRepository buttonActions;
  @Mock private com.expressai.application.port.out.TemplateHeaderImageRepository headerImages;
  @Mock private com.expressai.application.port.out.BotDocumentStorageGateway storage;

  private EditMessageTemplateUseCase service;

  @BeforeEach
  void setUp() {
    service = new EditMessageTemplateService(bots, templates, buttonActions, headerImages, storage);
    org.mockito.Mockito.lenient().when(templates.listTemplates("WABA_1")).thenReturn(List.of(
        new WhatsappTemplateGateway.TemplateSummary("tmpl-id-9", "promo", "APPROVED", "MARKETING", "es_ES"),
        new WhatsappTemplateGateway.TemplateSummary("tmpl-id-8", "other", "APPROVED", "MARKETING", "es_ES")));
  }

  private Bot botWithWaba() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "Personality", NOW.minusSeconds(86400));
    bot.setWhatsappBusinessAccountId("WABA_1", NOW.minusSeconds(86400));
    return bot;
  }

  private Command command() {
    return new Command(OWNER, BOT_ID, "tmpl-id-9", "promo", TemplateCategory.MARKETING,
        "Hola {{1}}, gracias", "Menú", "Pie", List.of("María"), List.of("Cancelar suscripción"),
        List.of());
  }

  @Test
  void editsTemplateWithBuiltComponentsAndButtons() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));

    service.edit(command());

    ArgumentCaptor<EditTemplateCommand> cmd = ArgumentCaptor.forClass(EditTemplateCommand.class);
    verify(templates).editTemplate(cmd.capture());
    assertThat(cmd.getValue().templateId()).isEqualTo("tmpl-id-9");
    assertThat(cmd.getValue().category()).isEqualTo(TemplateCategory.MARKETING);
    assertThat(cmd.getValue().quickReplyButtons()).containsExactly("Cancelar suscripción");
    // header + body + footer
    assertThat(cmd.getValue().components()).hasSize(3);
  }

  @Test
  void rejectsNonOwner() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));

    assertThatThrownBy(() -> service.edit(new Command(
        UserId.of("intruder"), BOT_ID, "tmpl-id-9", "promo", TemplateCategory.MARKETING,
        "Hola {{1}}, gracias", null, null, List.of("María"), List.of(), List.of())))
        .isInstanceOf(BotOwnershipException.class);
    verify(templates, never()).editTemplate(any());
  }

  @Test
  void rejectsMissingExampleForVariable() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));

    assertThatThrownBy(() -> service.edit(new Command(
        OWNER, BOT_ID, "tmpl-id-9", "promo", TemplateCategory.MARKETING,
        "Hola {{1}}, gracias", null, null, List.of(), List.of(), List.of())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("example");
    verify(templates, never()).editTemplate(any());
  }

  @Test
  void newHeaderImage_uploadsFreshHandleAndReplacesBinding() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(headerImages.findByBotIdAndTemplateName(BOT_ID, "promo")).thenReturn(Optional.of(
        new com.expressai.domain.entity.TemplateHeaderImage(
            BOT_ID, "promo", "bot-1/template-headers/old.jpg", "image/jpeg")));
    when(storage.download("bot-1/template-headers/new.png")).thenReturn(new byte[] {9});
    when(templates.uploadHeaderImage(new byte[] {9}, "image/png")).thenReturn("h:NEW");

    service.edit(new Command(OWNER, BOT_ID, "tmpl-id-9", "promo", TemplateCategory.MARKETING,
        "Cuerpo del mensaje", null, null, List.of(), List.of(), List.of(),
        "bot-1/template-headers/new.png", false));

    ArgumentCaptor<EditTemplateCommand> cmd = ArgumentCaptor.forClass(EditTemplateCommand.class);
    verify(templates).editTemplate(cmd.capture());
    var header = cmd.getValue().components().stream()
        .filter(c -> c.type().equals("HEADER")).findFirst().orElseThrow();
    assertThat(header.format()).isEqualTo("IMAGE");
    assertThat(header.example()).containsExactly("h:NEW");

    ArgumentCaptor<com.expressai.domain.entity.TemplateHeaderImage> binding =
        ArgumentCaptor.forClass(com.expressai.domain.entity.TemplateHeaderImage.class);
    verify(headerImages).put(binding.capture());
    assertThat(binding.getValue().storageKey()).isEqualTo("bot-1/template-headers/new.png");
    // the replaced image's bytes are cleaned up
    verify(storage).delete("bot-1/template-headers/old.jpg");
  }

  @Test
  void keepHeaderImage_reuploadsStoredBytesForFreshHandle() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(headerImages.findByBotIdAndTemplateName(BOT_ID, "promo")).thenReturn(Optional.of(
        new com.expressai.domain.entity.TemplateHeaderImage(
            BOT_ID, "promo", "bot-1/template-headers/keep.jpg", "image/jpeg")));
    when(storage.download("bot-1/template-headers/keep.jpg")).thenReturn(new byte[] {5});
    when(templates.uploadHeaderImage(new byte[] {5}, "image/jpeg")).thenReturn("h:KEPT");

    service.edit(new Command(OWNER, BOT_ID, "tmpl-id-9", "promo", TemplateCategory.MARKETING,
        "Cuerpo del mensaje", null, null, List.of(), List.of(), List.of(), null, true));

    ArgumentCaptor<EditTemplateCommand> cmd = ArgumentCaptor.forClass(EditTemplateCommand.class);
    verify(templates).editTemplate(cmd.capture());
    var header = cmd.getValue().components().stream()
        .filter(c -> c.type().equals("HEADER")).findFirst().orElseThrow();
    assertThat(header.example()).containsExactly("h:KEPT");
    verify(storage, never()).delete(any());
  }

  @Test
  void keepHeaderImage_withoutStoredImage_rejects() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(headerImages.findByBotIdAndTemplateName(BOT_ID, "promo")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.edit(new Command(
        OWNER, BOT_ID, "tmpl-id-9", "promo", TemplateCategory.MARKETING,
        "Cuerpo del mensaje", null, null, List.of(), List.of(), List.of(), null, true)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("no stored header image");
    verify(templates, never()).editTemplate(any());
  }

  @Test
  void removingImageHeader_dropsBindingAndDeletesStoredBytes() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(headerImages.findByBotIdAndTemplateName(BOT_ID, "promo")).thenReturn(Optional.of(
        new com.expressai.domain.entity.TemplateHeaderImage(
            BOT_ID, "promo", "bot-1/template-headers/old.jpg", "image/jpeg")));

    service.edit(command()); // text header, no image flags

    verify(headerImages).deleteByBotIdAndTemplateName(BOT_ID, "promo");
    verify(storage).delete("bot-1/template-headers/old.jpg");
    verify(templates, never()).uploadHeaderImage(any(), any());
  }

  @Test
  void refusesATemplateIdFromAnotherAccountOrUnderAnotherName() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    for (String id : List.of("someone-elses", "tmpl-id-8")) {
      assertThatThrownBy(() -> service.edit(new Command(OWNER, BOT_ID, id, "promo",
          TemplateCategory.MARKETING, "Cuerpo", null, null, List.of(), List.of(), List.of())))
          .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not found");
    }
    verify(templates, never()).editTemplate(any());
    org.mockito.Mockito.verifyNoInteractions(storage, headerImages, buttonActions);
  }

  @Test
  void refusesAnotherBotsPictureAndNeverReadsOrDeletesOne() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithWaba()));
    when(headerImages.findByBotIdAndTemplateName(BOT_ID, "promo")).thenReturn(Optional.of(
        new com.expressai.domain.entity.TemplateHeaderImage(
            BOT_ID, "promo", "bot-2/template-headers/theirs.jpg", "image/jpeg")));
    for (boolean keep : List.of(false, true)) {
      assertThatThrownBy(() -> service.edit(new Command(OWNER, BOT_ID, "tmpl-id-9", "promo",
          TemplateCategory.MARKETING, "Cuerpo", null, null, List.of(), List.of(), List.of(),
          keep ? null : "bot-2/template-headers/theirs.jpg", keep)))
          .isInstanceOf(IllegalArgumentException.class);
    }
    service.edit(command());
    org.mockito.Mockito.verifyNoInteractions(storage);
  }
}
