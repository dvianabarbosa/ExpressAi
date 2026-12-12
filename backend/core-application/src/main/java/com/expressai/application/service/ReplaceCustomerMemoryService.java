package com.expressai.application.service;

import com.expressai.application.port.in.ReplaceCustomerMemoryUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.valuetype.CustomerMemory;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ReplaceCustomerMemoryService implements ReplaceCustomerMemoryUseCase {

  private final ConversationRepository conversations;
  private final BotRepository bots;
  private final Clock clock;

  public ReplaceCustomerMemoryService(
      ConversationRepository conversations, BotRepository bots, Clock clock) {
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Conversation replace(Command command) {
    Conversation conversation = conversations.findById(command.conversationId())
        .orElseThrow(() -> new ConversationNotFoundException(command.conversationId()));
    Bot bot = bots.findById(conversation.botId())
        .orElseThrow(() -> new BotNotFoundException(conversation.botId()));
    bot.assertOwnedBy(command.requesterId());

    if (command.facts().size() > CustomerMemory.MAX_FACTS) {
      throw new IllegalArgumentException(
          "at most " + CustomerMemory.MAX_FACTS + " facts per customer");
    }
    // Validate every entry up front — a human typed these, so over-cap input (or a blank key) is
    // rejected outright rather than silently truncated or partially applied. This also keeps the
    // rejection independent of the clock: no fact is built (and no clock.now() taken) until the
    // whole list is known to be valid.
    for (Entry entry : command.facts()) {
      requireWithin(entry.key(), CustomerMemory.MAX_KEY_LENGTH, "fact key");
      requireWithin(entry.value(), CustomerMemory.MAX_VALUE_LENGTH, "fact value");
      if (entry.key() == null || entry.key().isBlank()) {
        throw new IllegalArgumentException("fact key must not be blank");
      }
    }
    if (command.facts().isEmpty()) {
      conversation.replaceCustomerMemory(null);
      return conversations.save(conversation);
    }
    Instant now = clock.now();
    CustomerMemory memory = CustomerMemory.EMPTY;
    for (Entry entry : command.facts()) {
      // A blank value is "drop this entry", not "store an empty fact" — handled inside remember()
      // via its forget() branch.
      memory = memory.remember(entry.key(), entry.value(), now).memory();
    }
    conversation.replaceCustomerMemory(memory);
    return conversations.save(conversation);
  }

  private static void requireWithin(String raw, int maxCodePoints, String what) {
    if (raw == null) return;
    String trimmed = raw.trim();
    if (trimmed.codePointCount(0, trimmed.length()) > maxCodePoints) {
      throw new IllegalArgumentException(
          what + " must be " + maxCodePoints + " characters or fewer");
    }
  }
}
