package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import java.util.List;

/** Public API: send an approved WhatsApp template to any phone number from the key's bot. */
public interface SendApiTemplateMessageUseCase {

  Result send(BotId botId, Command command);

  record Command(
      String idempotencyKey,
      String to,
      String template,
      String language,
      List<String> bodyParams,
      List<QuickReply> quickReplies,
      List<String> buttonParams) {

    public Command(
        String idempotencyKey, String to, String template, String language,
        List<String> bodyParams, List<QuickReply> quickReplies) {
      this(idempotencyKey, to, template, language, bodyParams, quickReplies, List.of());
    }

    public Command {
      // copyOf would NPE on a null element; validation reports those as invalid_params instead.
      bodyParams = bodyParams == null ? List.of()
          : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(bodyParams));
      quickReplies = quickReplies == null ? List.of()
          : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(quickReplies));
      buttonParams = buttonParams == null ? List.of()
          : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(buttonParams));
    }
  }

  record QuickReply(String title, String payload) {}

  /** {@code id} is the WhatsApp message id (wamid). */
  record Result(String id, String status) {}
}
