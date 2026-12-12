package com.expressai.domain.enums;

/** Lifecycle of a bot's website knowledge brief. NULL in the column (and {@code
 *  WebsiteKnowledge.NONE} in the domain) means the bot has no website. */
public enum WebsiteKnowledgeStatus {
  PENDING, READY, FAILED;

  public static WebsiteKnowledgeStatus fromString(String raw) {
    return raw == null || raw.isBlank() ? null : valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
  }
}
