package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Stages the image for a template's IMAGE header: validates and stores the bytes, returning the
 *  storage key the subsequent create/edit template request references as {@code headerImageKey}.
 *  Nothing is sent to Meta yet — that happens when the template itself is created/edited. */
public interface UploadTemplateHeaderImageUseCase {

  Result upload(Command command);

  record Command(UserId requesterId, BotId botId, byte[] bytes, String mimeType) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      Objects.requireNonNull(bytes, "bytes");
    }
  }

  record Result(String key) {}
}
