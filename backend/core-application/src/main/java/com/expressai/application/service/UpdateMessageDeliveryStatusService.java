package com.expressai.application.service;

import com.expressai.application.port.in.UpdateMessageDeliveryStatusUseCase;
import com.expressai.application.port.out.BroadcastRepository;
import com.expressai.application.port.out.ConversationRepository;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class UpdateMessageDeliveryStatusService implements UpdateMessageDeliveryStatusUseCase {

  private final ConversationRepository conversations;
  private final BroadcastRepository broadcasts;

  public UpdateMessageDeliveryStatusService(
      ConversationRepository conversations, BroadcastRepository broadcasts) {
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.broadcasts = Objects.requireNonNull(broadcasts, "broadcasts");
  }

  @Override
  public void update(Command command) {
    if (command == null || command.wabaMessageId() == null || command.status() == null) {
      return;
    }
    conversations.updateDeliveryStatusByWabaMessageId(
        command.wabaMessageId(), command.status(), command.failureReason());
    // The same wamid may belong to an announcement campaign — keep its recipient row in sync so the
    // report reflects delivered/read. No-ops for ordinary (non-campaign) messages.
    broadcasts.updateRecipientStatusByWabaMessageId(
        command.wabaMessageId(), command.status(), command.failureReason());
  }
}
