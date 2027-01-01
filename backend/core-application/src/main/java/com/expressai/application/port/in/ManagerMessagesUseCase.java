package com.expressai.application.port.in;

import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.AudioPayload;
import java.time.Instant;

public interface ManagerMessagesUseCase {
  boolean matches(String phoneNumberId);

  /** Whether an assistant answers the unlinked phones on the manager's number. */
  boolean shared(String phoneNumberId);

  boolean selfChat(String phoneNumberId, String recipient);
  /** @param reason what Meta answered, or null */
  void deliveryFailed(String receiver, String messageId, String reason);
  void observeWaba(String phoneNumberId, String wabaId);

  /** Whether this chat on this number belongs to the manager: it is not a customer's. */
  boolean manages(String phoneNumberId, String phone);

  record Incoming(String id, String phone, String text, AudioPayload voice, String action,
      String quotedId, Instant receivedAt, boolean retry,
      IngestIncomingWhatsappMessageUseCase.MediaPayload media) {
    @Override public String toString() { return "Manager message " + id; }

    public Incoming(String id, String phone, String text, AudioPayload voice, String action,
        String quotedId, Instant receivedAt, boolean retry) {
      this(id, phone, text, voice, action, quotedId, receivedAt, retry, null);
    }

    public Incoming(String id, String phone, String text, AudioPayload voice, String action,
        String quotedId, Instant receivedAt) {
      this(id, phone, text, voice, action, quotedId, receivedAt, false);
    }
    public Incoming(String id, String phone, String text, AudioPayload voice, String action,
        String quotedId) {
      this(id, phone, text, voice, action, quotedId, null);
    }
  }

  boolean privateEvent(String phoneNumberId, String phone, String id, Instant at);

  /** @return false when the message is for the assistant sharing the number. Nothing was done with
   *  it, so the customer path must handle it. */
  boolean receive(String phoneNumberId, Incoming message);
}
