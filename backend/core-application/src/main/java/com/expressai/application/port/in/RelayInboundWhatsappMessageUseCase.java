package com.expressai.application.port.in;

import java.time.Instant;

/** Emits the opt-in {@code message.received} webhook for an inbound WhatsApp text or template
 *  quick-reply tap. Runs before the AI pipeline and never throws. */
public interface RelayInboundWhatsappMessageUseCase {

  void relay(Command command);

  /** {@code from} is the sender's WhatsApp id (digits, no "+"). */
  record Command(
      String phoneNumberId,
      String messageId,
      String from,
      String text,
      String buttonPayload,
      String contextMessageId,
      Instant receivedAt) {}
}
