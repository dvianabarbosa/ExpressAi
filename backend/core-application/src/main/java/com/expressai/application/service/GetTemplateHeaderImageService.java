package com.expressai.application.service;

import com.expressai.application.port.in.GetTemplateHeaderImageUseCase;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.TemplateHeaderImageRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public final class GetTemplateHeaderImageService implements GetTemplateHeaderImageUseCase {

  private final BotRepository bots;
  private final TemplateHeaderImageRepository headerImages;
  private final BotDocumentStorageGateway storage;

  public GetTemplateHeaderImageService(
      BotRepository bots,
      TemplateHeaderImageRepository headerImages,
      BotDocumentStorageGateway storage) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.headerImages = Objects.requireNonNull(headerImages, "headerImages");
    this.storage = Objects.requireNonNull(storage, "storage");
  }

  @Override
  public Optional<HeaderImage> get(UserId requesterId, BotId botId, String templateName) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    if (templateName == null || templateName.isBlank()) {
      throw new IllegalArgumentException("template name is required");
    }
    return headerImages.findByBotIdAndTemplateName(botId, templateName.trim())
        .filter(image -> TemplateHeaderImages.belongsTo(botId.value(), image.storageKey()))
        .map(image -> new HeaderImage(storage.download(image.storageKey()), image.mimeType()));
  }
}
