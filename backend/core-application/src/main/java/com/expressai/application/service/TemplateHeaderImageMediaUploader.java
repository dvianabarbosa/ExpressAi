package com.expressai.application.service;

import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.TemplateHeaderImageRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.TemplateHeaderImage;
import com.expressai.domain.id.BotId;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Send-time half of template header images: WhatsApp requires an image-header template to carry
 *  its image as a per-message parameter, referencing media uploaded to the sending phone number.
 *  Senders call this once per campaign run (not per recipient) and reuse the returned media id
 *  for every message in the run. Empty when the template has no image header bound. */
@Service
final class TemplateHeaderImageMediaUploader {

  private final TemplateHeaderImageRepository headerImages;
  private final BotDocumentStorageGateway storage;
  private final WhatsappGateway whatsapp;

  TemplateHeaderImageMediaUploader(
      TemplateHeaderImageRepository headerImages,
      BotDocumentStorageGateway storage,
      WhatsappGateway whatsapp) {
    this.headerImages = Objects.requireNonNull(headerImages, "headerImages");
    this.storage = Objects.requireNonNull(storage, "storage");
    this.whatsapp = Objects.requireNonNull(whatsapp, "whatsapp");
  }

  Optional<String> uploadFor(BotId botId, String phoneNumberId, String templateName) {
    return headerImages.findByBotIdAndTemplateName(botId, templateName)
        .filter(image -> TemplateHeaderImages.belongsTo(botId.value(), image.storageKey()))
        .map(image -> whatsapp.uploadMedia(
            phoneNumberId,
            storage.download(image.storageKey()),
            image.mimeType(),
            filenameFor(image)));
  }

  private static String filenameFor(TemplateHeaderImage image) {
    String key = image.storageKey();
    int slash = key.lastIndexOf('/');
    return slash >= 0 ? key.substring(slash + 1) : key;
  }
}
