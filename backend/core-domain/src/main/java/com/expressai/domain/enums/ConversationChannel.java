package com.expressai.domain.enums;

import java.util.Locale;

/** The messaging channel a conversation runs on. A bot can serve several channels at once
 *  (WhatsApp via its WABA number, Instagram via its connected professional account, a website
 *  chat widget through the web chat relay); each conversation belongs to exactly one.
 *  Channel-specific features (templates, Flows, catalog, broadcasts) apply only to
 *  {@link #WHATSAPP} threads — Instagram is user-initiated DMs only, {@link #WEB} threads are
 *  a website visitor talking to a person (no AI turn, spec 2026-09-25-web-chat-relay-design), and
 *  {@link #DASHBOARD} is the owner's own thread with their assistant (openspec change assistant-supervisor):
 *  never a customer, never sent anywhere — a post is just a stored bubble. */
public enum ConversationChannel {
  WHATSAPP,
  INSTAGRAM,
  WEB,
  DASHBOARD,
  MANAGER;

  /** Parses a channel key, defaulting blank/null to {@link #WHATSAPP} (all pre-channel rows are
   *  WhatsApp) and rejecting unknown values. */
  public static ConversationChannel fromString(String value) {
    if (value == null || value.isBlank()) {
      return WHATSAPP;
    }
    try {
      return ConversationChannel.valueOf(value.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new IllegalArgumentException("unknown conversation channel: " + value);
    }
  }
}
