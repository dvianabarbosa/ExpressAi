package com.expressai.application.service;

import com.expressai.application.port.in.UploadTemplateHeaderImageUseCase;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotDocumentStorageGateway.StoredDocument;
import com.expressai.application.port.out.BotDocumentStorageGateway.StoredDocumentRequest;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Stages a template header image in the documents bucket. The extension encodes the mime type
 *  (see {@link TemplateHeaderImages}) so the later create/edit request only needs the key. */
@Service
public final class UploadTemplateHeaderImageService implements UploadTemplateHeaderImageUseCase {

  private final BotRepository bots;
  private final BotDocumentStorageGateway storage;
  private final IdGenerator ids;

  public UploadTemplateHeaderImageService(
      BotRepository bots, BotDocumentStorageGateway storage, IdGenerator ids) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.storage = Objects.requireNonNull(storage, "storage");
    this.ids = Objects.requireNonNull(ids, "ids");
  }

  @Override
  public Result upload(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    CreateMessageTemplateService.requireWaba(bot);

    String extension = TemplateHeaderImages.extensionFor(command.mimeType());
    if (command.bytes().length == 0) {
      throw new IllegalArgumentException("image file is empty");
    }
    if (command.bytes().length > TemplateHeaderImages.MAX_BYTES) {
      throw new IllegalArgumentException("header image exceeds the 5 MB WhatsApp limit");
    }

    StoredDocument stored = storage.upload(new StoredDocumentRequest(
        command.bytes(),
        command.mimeType(),
        TemplateHeaderImages.folderFor(bot.id().value()),
        ids.newId() + "." + extension));
    return new Result(stored.key());
  }
}
