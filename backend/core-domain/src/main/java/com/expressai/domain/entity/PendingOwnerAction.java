package com.expressai.domain.entity;

import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Execution arguments for approved email and calendar proposals. */
public record PendingOwnerAction(
    ConversationId conversationId,
    String tool,
    Map<String, String> args,
    String summary,
    Instant expiresAt) {

  public PendingOwnerAction {
    Objects.requireNonNull(conversationId, "conversationId");
    if (tool == null || tool.isBlank()) {
      throw new IllegalArgumentException("tool must not be blank");
    }
    args = Collections.unmodifiableMap(
        new LinkedHashMap<>(Objects.requireNonNull(args, "args")));
    summary = Objects.requireNonNull(summary, "summary");
    Objects.requireNonNull(expiresAt, "expiresAt");
  }
}
