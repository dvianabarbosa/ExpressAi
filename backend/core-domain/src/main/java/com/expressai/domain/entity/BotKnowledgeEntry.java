package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import java.time.Instant;
import java.util.Objects;

/** One note of what the assistant knows, written by the owner or proposed by the supervisor and
 *  approved. Every channel reads all of them. */
public record BotKnowledgeEntry(
    String id,
    BotId botId,
    String title,
    String body,
    Source source,
    Instant createdAt,
    Instant updatedAt) {

  public static final int TITLE_MAX_LENGTH = 120;
  public static final int BODY_MAX_LENGTH = 2000;

  public enum Source { OWNER, SUPERVISOR }

  public BotKnowledgeEntry {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(botId, "botId");
    title = require(title, TITLE_MAX_LENGTH, "title");
    body = require(body, BODY_MAX_LENGTH, "body");
    Objects.requireNonNull(source, "source");
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(updatedAt, "updatedAt");
  }

  public BotKnowledgeEntry edited(String newTitle, String newBody, Instant now) {
    return new BotKnowledgeEntry(id, botId, newTitle, newBody, source, createdAt, now);
  }

  private static String require(String raw, int max, String what) {
    String text = raw == null ? "" : raw.strip();
    if (text.isEmpty()) {
      throw new IllegalArgumentException(what + " must not be blank");
    }
    if (text.length() > max) {
      throw new IllegalArgumentException(what + " must be " + max + " characters or fewer");
    }
    return text;
  }
}
