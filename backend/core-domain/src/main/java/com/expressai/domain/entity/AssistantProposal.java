package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/** Something the assistant wants to do and may not do on its own: it runs only when the owner
 *  approves it (openspec change assistant-supervisor). */
public record AssistantProposal(
    String id,
    BotId botId,
    ConversationId ownerConversationId,
    Kind kind,
    Map<String, Object> payload,
    String summary,
    Status status,
    Instant createdAt,
    Instant expiresAt,
    Instant decidedAt) {

  public static final Duration TTL = Duration.ofDays(7);

  public enum Kind {
    SEND_EMAIL("send_email"),
    REPLY_EMAIL("reply_email"),
    UPDATE_CALENDAR_EVENT("update_calendar_event"),
    CANCEL_CALENDAR_EVENT("cancel_calendar_event"),
    CONFIGURE_AUTOMATION("configure_automation"),
    ADD_KNOWLEDGE_ENTRY("add_knowledge_entry"),
    EDIT_INSTRUCTIONS("propose_instructions_edit"),
    RESTORE_INSTRUCTIONS("propose_instructions_restore"),
    CHANGE_SETTINGS("propose_settings_change"),
    DASHBOARD_ACTION("dashboard_change");

    public boolean instructions() {
      return this == EDIT_INSTRUCTIONS || this == RESTORE_INSTRUCTIONS;
    }

    private final String tool;

    Kind(String tool) {
      this.tool = tool;
    }

    /** The name the action log records. */
    public String tool() {
      return tool;
    }
  }

  /** CANCELLED is the owner saying no; FAILED is an approved action that could not be carried
   *  out. The action log records both as not run. */
  public enum Status { PENDING, EXECUTING, EXECUTED, CANCELLED, FAILED, EXPIRED }

  public AssistantProposal {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(botId, "botId");
    Objects.requireNonNull(ownerConversationId, "ownerConversationId");
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(payload, "payload");
    Objects.requireNonNull(summary, "summary");
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(expiresAt, "expiresAt");
  }

  public static AssistantProposal pending(String id, BotId botId, ConversationId ownerThread,
      Kind kind, Map<String, Object> payload, String summary, Instant now) {
    return new AssistantProposal(id, botId, ownerThread, kind, payload, summary, Status.PENDING,
        now, now.plus(TTL), null);
  }

  /** A payload value as text, empty when absent. */
  public String text(String key) {
    Object value = payload.get(key);
    return value == null ? "" : String.valueOf(value);
  }
}
