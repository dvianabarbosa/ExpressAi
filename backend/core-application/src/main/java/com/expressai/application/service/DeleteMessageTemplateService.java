package com.expressai.application.service;

import com.expressai.application.port.in.DeleteMessageTemplateUseCase;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.TemplateHeaderImageRepository;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class DeleteMessageTemplateService implements DeleteMessageTemplateUseCase {

  private final BotRepository bots;
  private final WhatsappTemplateGateway templates;
  private final TemplateHeaderImageRepository headerImages;
  private final BotDocumentStorageGateway storage;

  public DeleteMessageTemplateService(
      BotRepository bots,
      WhatsappTemplateGateway templates,
      TemplateHeaderImageRepository headerImages,
      BotDocumentStorageGateway storage) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.templates = Objects.requireNonNull(templates, "templates");
    this.headerImages = Objects.requireNonNull(headerImages, "headerImages");
    this.storage = Objects.requireNonNull(storage, "storage");
  }

  @Override
  public void delete(UserId requesterId, BotId botId, String templateName) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    String wabaId = CreateMessageTemplateService.requireWaba(bot);
    if (templateName == null || templateName.isBlank()) {
      throw new IllegalArgumentException("template name is required");
    }
    String name = templateName.trim();
    templates.deleteTemplate(wabaId, name);
    // Clean up the header-image binding and its stored bytes; best-effort — the template is
    // already gone on Meta's side.
    headerImages.findByBotIdAndTemplateName(botId, name).ifPresent(image -> {
      headerImages.deleteByBotIdAndTemplateName(botId, name);
      if (!TemplateHeaderImages.belongsTo(botId.value(), image.storageKey())) return;
      try {
        storage.delete(image.storageKey());
      } catch (RuntimeException ignored) {
        // orphaned object, not worth failing the delete
      }
    });
  }
}
