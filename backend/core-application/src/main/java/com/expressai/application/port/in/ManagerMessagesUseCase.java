package com.expressai.application.port.in;

import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.AudioPayload;

public interface ManagerMessagesUseCase {
  boolean matches(String phoneNumberId);
  record Incoming(String id, String phone, String text, AudioPayload voice, String action,
      String quotedId) {}

  void receive(Incoming message);
}
