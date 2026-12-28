package com.expressai.application.service;

import com.expressai.application.port.in.SendConversationMediaUseCase;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.enums.MessageMediaType;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.id.MessageId;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

/** Sends an operator-attached image/document over WhatsApp and records it in the thread. Mirrors
 *  {@link SendConversationReplyService}: the manual send pauses the bot. The WhatsApp upload runs
 *  first (an invalid file fails the request before anything is persisted); the bytes are also
 *  archived to our object store so the dashboard can keep rendering the attachment after
 *  WhatsApp's copy expires. */
@Service
public final class SendConversationMediaService implements SendConversationMediaUseCase {

  /** Types WhatsApp renders as a photo. Everything else allowed below rides as a document. */
  private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

  private static final Set<String> DOCUMENT_TYPES = Set.of(
      "application/pdf",
      "text/plain",
      "text/csv",
      "application/msword",
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      "application/vnd.ms-excel",
      "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

  /** WhatsApp rejects images above 5 MB; documents are bounded by the app's multipart ceiling. */
  private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
  private static final long MAX_DOCUMENT_BYTES = 10L * 1024 * 1024;

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final ProcessedMessageStore processedMessages;
  private final WhatsappGateway whatsapp;
  private final BotDocumentStorageGateway storage;
  private final IdGenerator ids;
  private final Clock clock;

  public SendConversationMediaService(
      BotRepository bots,
      ConversationRepository conversations,
      ProcessedMessageStore processedMessages,
      WhatsappGateway whatsapp,
      BotDocumentStorageGateway storage,
      IdGenerator ids,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.processedMessages = Objects.requireNonNull(processedMessages, "processedMessages");
    this.whatsapp = Objects.requireNonNull(whatsapp, "whatsapp");
    this.storage = Objects.requireNonNull(storage, "storage");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Message send(Command command) {
    Conversation conversation = conversations.findById(command.conversationId())
        .orElseThrow(() -> new ConversationNotFoundException(command.conversationId()));
    if (command.expectedBot() != null && (!command.expectedBot().equals(conversation.botId())
        || conversation.isOwnerAdmin())) {
      throw new ConversationNotFoundException(command.conversationId());
    }
    Bot bot = bots.findById(conversation.botId())
        .orElseThrow(() -> new BotNotFoundException(conversation.botId()));
    bot.assertOwnedBy(command.requesterId());

    // Media replies are WhatsApp-only for now: Instagram attachment sends need URL-hosted media,
    // which this path doesn't produce yet. Reject clearly instead of failing on the WABA call.
    if (conversation.channel() != ConversationChannel.WHATSAPP) {
      throw new IllegalArgumentException("attachments are not supported on Instagram yet");
    }

    MessageMediaType mediaType = validate(command);
    String phoneNumberId = bot.whatsappPhoneNumberId().orElseThrow();
    String wabaMediaId = whatsapp.uploadMedia(
        phoneNumberId, command.bytes(), command.mimeType(), command.filename());

    // Best-effort archive — a failed S3 write must not block the send; the bubble just loses
    // its preview.
    String storageKey = null;
    try {
      BotDocumentStorageGateway.StoredDocument stored = storage.upload(
          new BotDocumentStorageGateway.StoredDocumentRequest(
              command.bytes(),
              command.mimeType(),
              bot.id().value() + "/chat-media",
              ids.newId() + "-" + sanitizeFilename(command.filename())));
      storageKey = stored.key();
    } catch (RuntimeException ignored) {
      // keep going — WhatsApp already accepted the media
    }

    Instant now = clock.now();
    String filename = command.filename().isBlank() ? null : command.filename();
    Message sent = conversation.appendManualAssistantMediaMessage(
        MessageId.of(ids.newId()),
        messageContent(command, mediaType, bot.language()),
        now,
        mediaType,
        command.mimeType(),
        filename,
        storageKey);
    conversations.save(conversation);

    String caption = command.caption().isBlank() ? null : command.caption();
    String wamid = mediaType == MessageMediaType.IMAGE
        ? whatsapp.sendImage(phoneNumberId, conversation.jid(), wabaMediaId, caption)
        : whatsapp.sendDocument(phoneNumberId, conversation.jid(), wabaMediaId, caption, filename);
    if (command.expectedBot() != null && (wamid == null || wamid.isBlank())) {
      throw new IllegalStateException("missing delivery acknowledgement");
    }
    if (wamid != null) {
      conversations.attachWabaMessageId(sent.id(), wamid);
      processedMessages.recordIfAbsent(wamid);
    }
    return sent;
  }

  static MessageMediaType validate(Command command) {
    MessageMediaType mediaType = classify(command.mimeType());
    long maxBytes = mediaType == MessageMediaType.IMAGE ? MAX_IMAGE_BYTES : MAX_DOCUMENT_BYTES;
    if (command.bytes().length > maxBytes) {
      throw new IllegalArgumentException(
          "file exceeds the " + (maxBytes / (1024 * 1024)) + " MB limit for this type");
    }
    return mediaType;
  }

  private static MessageMediaType classify(String mimeType) {
    String normalized = mimeType.toLowerCase(java.util.Locale.ROOT).trim();
    if (IMAGE_TYPES.contains(normalized)) {
      return MessageMediaType.IMAGE;
    }
    if (DOCUMENT_TYPES.contains(normalized)) {
      return MessageMediaType.DOCUMENT;
    }
    throw new IllegalArgumentException("unsupported attachment type: " + mimeType);
  }

  /** Thread-view text for the bubble: the caption when present, else a language-matched marker. */
  private static String messageContent(
      Command command, MessageMediaType mediaType, String language) {
    if (!command.caption().isBlank()) {
      return command.caption();
    }
    if (mediaType == MessageMediaType.IMAGE) {
      return "en".equals(language) ? "[Image]" : "[Imagen]";
    }
    String label = "en".equals(language) ? "[Document]" : "[Documento]";
    return command.filename().isBlank() ? label : label + " " + command.filename();
  }

  private static String sanitizeFilename(String filename) {
    String safe = filename.replaceAll("[^A-Za-z0-9._-]", "_");
    return safe.isBlank() ? "attachment" : safe;
  }
}
