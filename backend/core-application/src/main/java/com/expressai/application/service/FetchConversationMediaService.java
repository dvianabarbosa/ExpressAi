package com.expressai.application.service;

import com.expressai.application.port.in.FetchConversationMediaUseCase;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Message;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.id.BotId;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public final class FetchConversationMediaService implements FetchConversationMediaUseCase {

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final BotDocumentStorageGateway storage;

  public FetchConversationMediaService(
      BotRepository bots,
      ConversationRepository conversations,
      BotDocumentStorageGateway storage) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.storage = Objects.requireNonNull(storage, "storage");
  }

  @Override
  public Optional<MediaContent> fetch(Command command) {
    BotId botId = conversations.findBotId(command.conversationId())
        .orElseThrow(() -> new ConversationNotFoundException(command.conversationId()));
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(command.requesterId());

    Optional<Message> message =
        conversations.findMessage(command.conversationId(), command.messageId());
    if (message.isEmpty() || message.get().mediaStorageKey().isEmpty()) {
      return Optional.empty();
    }
    Message m = message.get();
    byte[] bytes = storage.download(m.mediaStorageKey().get());
    if (bytes == null || bytes.length == 0) {
      return Optional.empty();
    }
    return Optional.of(new MediaContent(
        bytes,
        m.mediaMimeType().orElse("application/octet-stream"),
        m.mediaFilename().orElse(null)));
  }
}
