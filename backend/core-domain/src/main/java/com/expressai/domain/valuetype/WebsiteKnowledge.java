package com.expressai.domain.valuetype;

import com.expressai.domain.enums.WebsiteKnowledgeStatus;
import java.time.Instant;
import java.util.Optional;

/** The brief the platform wrote after reading the bot's website, plus its fetch state. {@link
 *  #NONE} when the bot has no website. Immutable: every transition returns a new value. */
public record WebsiteKnowledge(
    WebsiteKnowledgeStatus status,
    String brief,
    Instant requestedAt,
    Instant fetchedAt,
    String error) {

  public static final int MAX_BRIEF_CHARS = 6000;
  public static final int MAX_ERROR_CHARS = 500;
  public static final WebsiteKnowledge NONE = new WebsiteKnowledge(null, null, null, null, null);

  public static WebsiteKnowledge pending(Instant now) {
    return new WebsiteKnowledge(WebsiteKnowledgeStatus.PENDING, null, now, null, null);
  }

  public WebsiteKnowledge ready(String newBrief, Instant now) {
    String text = newBrief == null ? "" : newBrief.strip();
    if (text.length() > MAX_BRIEF_CHARS) {
      text = text.substring(0, MAX_BRIEF_CHARS);
    }
    return new WebsiteKnowledge(WebsiteKnowledgeStatus.READY, text, requestedAt, now, null);
  }

  public WebsiteKnowledge failed(String reason, Instant now) {
    String text = reason == null || reason.isBlank() ? "unknown error" : reason.strip();
    if (text.length() > MAX_ERROR_CHARS) {
      text = text.substring(0, MAX_ERROR_CHARS);
    }
    return new WebsiteKnowledge(WebsiteKnowledgeStatus.FAILED, null, requestedAt, now, text);
  }

  public boolean isPending() {
    return status == WebsiteKnowledgeStatus.PENDING;
  }

  public boolean isReady() {
    return status == WebsiteKnowledgeStatus.READY && brief != null && !brief.isBlank();
  }

  public Optional<String> readyBrief() {
    return isReady() ? Optional.of(brief) : Optional.empty();
  }
}
