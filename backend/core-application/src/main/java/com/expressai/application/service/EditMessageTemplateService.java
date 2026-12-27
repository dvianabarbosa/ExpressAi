package com.expressai.application.service;

import com.expressai.application.port.in.EditMessageTemplateUseCase;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.TemplateButtonActionRepository;
import com.expressai.application.port.out.TemplateHeaderImageRepository;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.Component;
import com.expressai.application.port.out.WhatsappTemplateGateway.EditTemplateCommand;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.TemplateHeaderImage;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public final class EditMessageTemplateService implements EditMessageTemplateUseCase {

  private final BotRepository bots;
  private final WhatsappTemplateGateway templates;
  private final TemplateButtonActionRepository buttonActions;
  private final TemplateHeaderImageRepository headerImages;
  private final BotDocumentStorageGateway storage;

  public EditMessageTemplateService(
      BotRepository bots,
      WhatsappTemplateGateway templates,
      TemplateButtonActionRepository buttonActions,
      TemplateHeaderImageRepository headerImages,
      BotDocumentStorageGateway storage) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.templates = Objects.requireNonNull(templates, "templates");
    this.buttonActions = Objects.requireNonNull(buttonActions, "buttonActions");
    this.headerImages = Objects.requireNonNull(headerImages, "headerImages");
    this.storage = Objects.requireNonNull(storage, "storage");
  }

  @Override
  public void edit(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    String wabaId = CreateMessageTemplateService.requireWaba(bot);
    if (command.category() == null) {
      throw new IllegalArgumentException("category is required");
    }
    // Meta edits by template id alone, with a token that reaches every connected account.
    if (templates.listTemplates(wabaId).stream().noneMatch(t ->
        command.templateId().equals(t.id()) && command.templateName().equals(t.name()))) {
      throw new IllegalArgumentException("template not found on this bot's WhatsApp Business Account");
    }

    // An edit resends the full component set, so an IMAGE header needs a fresh Meta upload handle
    // even when the image itself is unchanged (keepHeaderImage re-reads the stored copy).
    Optional<TemplateHeaderImage> existing =
        headerImages.findByBotIdAndTemplateName(bot.id(), command.templateName())
            .filter(image -> TemplateHeaderImages.belongsTo(bot.id().value(), image.storageKey()));
    String newImageKey = CreateMessageTemplateService.normalizeKey(command.headerImageKey());
    String headerImageHandle = null;
    TemplateHeaderImage headerImage = null;
    if (newImageKey != null) {
      TemplateHeaderImages.requireOwn(bot.id().value(), newImageKey);
      String mimeType = TemplateHeaderImages.mimeFromKey(newImageKey);
      headerImageHandle = templates.uploadHeaderImage(storage.download(newImageKey), mimeType);
      headerImage = new TemplateHeaderImage(
          bot.id(), command.templateName(), newImageKey, mimeType);
    } else if (command.keepHeaderImage()) {
      TemplateHeaderImage kept = existing.orElseThrow(() -> new IllegalArgumentException(
          "this template has no stored header image to keep — upload one"));
      headerImageHandle =
          templates.uploadHeaderImage(storage.download(kept.storageKey()), kept.mimeType());
      headerImage = kept;
    }

    List<Component> components = MessageTemplateComponents.build(
        command.bodyText(), command.headerText(), command.footerText(), command.bodyExamples(),
        headerImageHandle);
    List<String> buttons = MessageTemplateComponents.normalizeButtons(command.quickReplyButtons());

    templates.editTemplate(
        new EditTemplateCommand(command.templateId(), command.category(), components, buttons));
    buttonActions.replaceForTemplate(
        bot.id(), command.templateName(),
        MessageTemplateComponents.toBindings(bot.id(), command.templateName(), command.buttonActions()));

    if (headerImage != null) {
      headerImages.put(headerImage);
    } else {
      headerImages.deleteByBotIdAndTemplateName(bot.id(), command.templateName());
    }
    // A replaced or removed image leaves its old object behind; drop it best-effort (the binding
    // row is already updated, so a failed delete only orphans bytes).
    String currentKey = headerImage == null ? null : headerImage.storageKey();
    existing
        .filter(prev -> !prev.storageKey().equals(currentKey))
        .ifPresent(prev -> {
          try {
            storage.delete(prev.storageKey());
          } catch (RuntimeException ignored) {
            // orphaned object, not worth failing the edit
          }
        });
  }
}
