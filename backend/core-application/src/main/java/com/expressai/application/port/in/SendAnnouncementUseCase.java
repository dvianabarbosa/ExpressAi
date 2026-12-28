package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Owner-triggered announcement: sends a chosen approved template (with operator-supplied variable
 *  values) to an explicit subset of the bot's existing contacts, through the app's WhatsApp gateway.
 *  Each send is recorded in the contact's conversation thread and grouped under a {@code Broadcast}
 *  campaign so the operator can later see who received and read it. Distinct from the bot-bound
 *  daily-reminder blast ({@link SendContactBroadcastUseCase}), which this leaves untouched. */
public interface SendAnnouncementUseCase {

  Result run(Command command);

  record Audience(String sender, Map<ConversationId, WhatsappJid> recipients) {
    public Audience {
      Objects.requireNonNull(sender);
      recipients = Map.copyOf(recipients);
    }
  }

  record Command(
      UserId requesterId,
      BotId botId,
      String templateName,
      String language,
      List<String> headerParams,
      List<String> bodyParams,
      List<String> quickReplyPayloads,
      List<ConversationId> recipients,
      Audience approved) {

    public Command(UserId requesterId, BotId botId, String templateName, String language,
        List<String> headerParams, List<String> bodyParams, List<String> quickReplyPayloads,
        List<ConversationId> recipients) {
      this(requesterId, botId, templateName, language, headerParams, bodyParams, quickReplyPayloads,
          recipients, null);
    }

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      if (templateName == null || templateName.isBlank()) {
        throw new IllegalArgumentException("templateName must not be blank");
      }
      if (language == null || language.isBlank()) {
        throw new IllegalArgumentException("language must not be blank");
      }
      headerParams = List.copyOf(headerParams == null ? List.of() : headerParams);
      bodyParams = List.copyOf(bodyParams == null ? List.of() : bodyParams);
      quickReplyPayloads = List.copyOf(quickReplyPayloads == null ? List.of() : quickReplyPayloads);
      recipients = List.copyOf(recipients == null ? List.of() : recipients);
      if (recipients.isEmpty()) {
        throw new IllegalArgumentException("at least one recipient is required");
      }
    }
  }

  /** @param broadcastId the recorded campaign; @param totalRecipients contacts resolved and queued;
   *  @param sent messages actually dispatched to the gateway. */
  record Result(BroadcastId broadcastId, int totalRecipients, int sent) {}
}
