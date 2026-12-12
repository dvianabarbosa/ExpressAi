package com.expressai.domain.enums;

public enum MessageRole {
  USER,
  ASSISTANT,
  /** A message the business owner sent from the WhatsApp Business mobile app, mirrored to us via
   *  the {@code smb_message_echoes} Coexistence webhook. Distinct from {@link #ASSISTANT}: it is a
   *  human reply typed on the phone, not the bot (Cloud API) and not an operator's panel "manual
   *  reply" (an {@code ASSISTANT} message with {@code manualReply=true}). */
  OWNER;
}
