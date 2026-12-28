package com.expressai.application.policy;

import java.util.Optional;

/** Classification is independent of the surface. Each mode further restricts its own tools. */
public final class OwnerActionPolicy {

  public enum Level { DIRECT, APPROVAL }

  private OwnerActionPolicy() {}

  public static Optional<Level> level(String tool) {
    if (tool == null) return Optional.empty();
    return switch (tool) {
      case "get_bot_overview", "get_bot_metrics", "query_activity", "list_automations",
          "search_email", "read_email", "list_calendar_events", "list_conversations",
          "read_conversation", "delegate_read", "read_website_knowledge", "web_search",
          "web_fetch", "remember_owner_fact", "set_owner_reminder", "create_calendar_event",
          "start_background_task", "cancel_background_task", "note_progress", "offer_connection",
          "show_assistant_picker", "dashboard_actions", "dashboard_read", "dashboard_link",
          "leave_supervisor_note", "pause_conversation", "resume_conversation",
          "flag_conversation", "read_assistant_instructions", "preview_instructions" ->
          Optional.of(Level.DIRECT);
      case "dashboard_change", "send_email", "reply_email", "update_calendar_event", "cancel_calendar_event",
          "propose_instructions_edit", "propose_instructions_restore", "propose_settings_change",
          "configure_automation", "propose_automation_change", "propose_knowledge_entry" ->
          Optional.of(Level.APPROVAL);
      default -> Optional.empty();
    };
  }
}
