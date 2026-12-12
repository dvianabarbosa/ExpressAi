package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Optional;

/** Fetches the stored header image of an image-header template so the dashboard can render a
 *  preview (the storage bucket is private; bytes are streamed through the backend). */
public interface GetTemplateHeaderImageUseCase {

  Optional<HeaderImage> get(UserId requesterId, BotId botId, String templateName);

  record HeaderImage(byte[] bytes, String mimeType) {}
}
