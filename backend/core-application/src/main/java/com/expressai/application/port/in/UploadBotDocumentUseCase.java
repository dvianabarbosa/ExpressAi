package com.expressai.application.port.in;

import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/**
 * Uploads a single knowledge document (PDF or text) against a bot the requesting user owns.
 * Bytes are pushed to object storage, text is extracted, and a DOCUMENT-type {@link BotAsset} is
 * persisted recording the extracted text alongside the public URL.
 */
public interface UploadBotDocumentUseCase {

  BotAsset upload(Command command);

  record Command(
      UserId requestingUser,
      BotId botId,
      byte[] bytes,
      String contentType,
      String originalFilename) {

    public Command {
      Objects.requireNonNull(requestingUser, "requestingUser");
      Objects.requireNonNull(botId, "botId");
      Objects.requireNonNull(bytes, "bytes");
      if (bytes.length == 0) {
        throw new IllegalArgumentException("bytes must not be empty");
      }
      if (contentType == null || contentType.isBlank()) {
        throw new IllegalArgumentException("contentType must not be blank");
      }
      if (originalFilename == null || originalFilename.isBlank()) {
        throw new IllegalArgumentException("originalFilename must not be blank");
      }
    }
  }
}
