package com.expressai.domain.enums;

/** Something the assistant can announce it now works with. Wider than {@link ConversationChannel}
 *  on purpose: Google Calendar and Gmail are tools (integrations), never customer channels. */
public enum Connection {
  WHATSAPP,
  INSTAGRAM,
  GOOGLE_CALENDAR,
  GMAIL;

  /** The connection a customer channel corresponds to. */
  public static Connection of(ConversationChannel channel) {
    return switch (channel) {
      case INSTAGRAM -> INSTAGRAM;
      default -> WHATSAPP;
    };
  }
}
