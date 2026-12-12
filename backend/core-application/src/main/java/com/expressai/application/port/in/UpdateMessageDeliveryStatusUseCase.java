package com.expressai.application.port.in;

import com.expressai.domain.enums.MessageDeliveryStatus;

/**
 * Updates an outbound message's delivery status after a WhatsApp Cloud API {@code statuses}
 * webhook event is received. Idempotent and tolerant of unknown wamids — Meta also emits
 * statuses for messages we never persisted (echoes of messages sent outside this system).
 */
public interface UpdateMessageDeliveryStatusUseCase {

  void update(Command command);

  /** {@code failureReason} is Meta's error description for a FAILED status; null otherwise. */
  record Command(String wabaMessageId, MessageDeliveryStatus status, String failureReason) {}
}
