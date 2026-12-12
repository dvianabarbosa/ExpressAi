package com.expressai.application.service.support;

import com.expressai.application.port.out.OwnerAiGateway.ToolCall;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.ConversationId;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

/** Runs one tool call of a proactive wake. Anything that is not a read, a lever on one of the
 *  wake's own conversations or a proposal is refused, whatever the model asks for. */
public interface WakeToolDispatcher {

  String dispatchInWake(Bot bot, Conversation ownerThread, ToolCall call, Instant now,
      Duration remaining, Set<ConversationId> eventConversations);
}
