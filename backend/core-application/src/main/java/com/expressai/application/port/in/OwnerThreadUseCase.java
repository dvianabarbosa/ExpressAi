package com.expressai.application.port.in;

import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Message;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;

/** The owner's persisted conversation with their assistant in the dashboard. Every method fails
 *  with {@code BotNotFoundException} for a bot the caller does not own. */
public interface OwnerThreadUseCase {

  int MESSAGE_MAX_LENGTH = 2000;

  /** Creates the thread on first call.
   *
   *  @param after only messages after this id; null for the latest page */
  View view(UserId userId, BotId botId, String after);

  /** Stores the owner's message and queues the turn that answers it. */
  Message send(UserId userId, BotId botId, String text);

  void markRead(UserId userId, BotId botId);

  /** Clears the AI context and owner memory and declines every pending proposal. */
  void reset(UserId userId, BotId botId);

  void chooseEmails(UserId userId, BotId botId, boolean brief, boolean urgent);

  /** @param working a turn is still owed for the owner's last message */
  record View(String conversationId, List<Message> messages, List<AssistantProposal> proposals,
      int unread, boolean working, boolean briefEmail, boolean urgentEmail) {}
}
