package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import java.time.Instant;

/** The text displaced by a change. Source identifies the change that displaced it. */
public record InstructionVersion(String id, BotId botId, String body, Source source, Instant createdAt) {
  public enum Source { OWNER, MANAGER, RESTORE }
}
