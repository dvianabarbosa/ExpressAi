package com.expressai.domain.entity;

import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** One gated owner-agent action awaiting the owner's deterministic YES (spec
 *  2026-08-29-owner-admin-agent §5). At most one lives per conversation — a new one replaces
 *  the old — and it expires 10 minutes after creation (expiry is data; "active" is decided at
 *  lookup). The LLM can only CREATE these; only the router's exact-match YES executes one. */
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
