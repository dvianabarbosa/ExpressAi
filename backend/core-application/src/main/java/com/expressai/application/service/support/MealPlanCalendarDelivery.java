package com.expressai.application.service.support;

import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.MessageMediaType;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.id.MessageId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Ships a meal-plan .ics to the customer as a WhatsApp document and records it in the thread.
 *  Shared by the in-chat {@code send_meal_plan_calendar} tool handler and the weekly plan sender —
 *  instantiated inline from each caller's existing dependencies, like {@link BotKnowledgeLoader}.
 *
 *  <p>Order mirrors {@link com.expressai.application.service.SendConversationMediaService}: the
 *  WhatsApp upload+send run first (a rejection fails the call before anything is persisted), the
 *  bytes are archived best-effort so the dashboard keeps a preview, and the media message is then
 *  appended. The CALLER persists the conversation and attaches the returned wamid. */
public final class MealPlanCalendarDelivery {

  public static final String FILENAME = "plan-semanal.ics";

  /** Meta's media upload rejects {@code text/calendar} outright (verified against the live Graph
   *  API); {@code text/plain} is on the allowed list and phones open the downloaded document by
   *  its {@code .ics} extension, so the calendar import still works. */
  public static final String UPLOAD_MIME = "text/plain";

  /** The accurate mime for our own archive copy (the dashboard is not bound by Meta's list). */
  private static final String ARCHIVE_MIME = "text/calendar";

  public record Delivered(Message message, String wamid) {}

  private final WhatsappGateway whatsapp;
  private final BotDocumentStorageGateway storage;
  private final IdGenerator ids;

  public MealPlanCalendarDelivery(
      WhatsappGateway whatsapp, BotDocumentStorageGateway storage, IdGenerator ids) {
    this.whatsapp = Objects.requireNonNull(whatsapp, "whatsapp");
    this.storage = Objects.requireNonNull(storage, "storage");
    this.ids = Objects.requireNonNull(ids, "ids");
  }

  /** {@code origin} is {@code BULK} when the attachment rides a weekly send, null in a chat. */
  public Delivered deliver(Bot bot, Conversation conversation,
      List<MealPlanCalendar.Event> events, Instant now, MessageOrigin origin) {
    byte[] bytes = MealPlanCalendar.ics(events, now);
    String phoneNumberId = bot.whatsappPhoneNumberId().orElseThrow();
    String mediaId = whatsapp.uploadMedia(phoneNumberId, bytes, UPLOAD_MIME, FILENAME);
    String wamid = whatsapp.sendDocument(phoneNumberId, conversation.jid(), mediaId, null, FILENAME);

    String storageKey = null;
    try {
      BotDocumentStorageGateway.StoredDocument stored = storage.upload(
          new BotDocumentStorageGateway.StoredDocumentRequest(
              bytes, ARCHIVE_MIME, bot.id().value() + "/chat-media",
              ids.newId() + "-" + FILENAME));
      storageKey = stored.key();
    } catch (RuntimeException ignored) {
      // best-effort archive — WhatsApp already accepted the media; the bubble loses its preview
    }

    String label = "en".equals(bot.language()) ? "[Document] " : "[Documento] ";
    Message message = conversation.appendAssistantMediaMessage(
        MessageId.of(ids.newId()), label + FILENAME, now,
        MessageMediaType.DOCUMENT, ARCHIVE_MIME, FILENAME, storageKey, origin);
    return new Delivered(message, wamid);
  }
}
