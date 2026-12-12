package com.expressai.domain.valuetype;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One WhatsApp Flow survey of a bot (the SURVEYS automation). A bot can run several; they are
 * stored as a JSON array on the bot and each is identified by {@link #id} (platform-generated,
 * stable across edits) and triggered by its own {@link #triggerCommand}.
 *
 * <p>The owner authors the questions in the dashboard; the platform generates the Flow JSON,
 * creates and publishes the flow on the bot's WABA, and records the resulting {@link #flowId} /
 * {@link #flowScreen} here. A customer message matching {@link #triggerCommand} gets the flow;
 * the submitted answers come back as an {@code nfm_reply} and are emailed to the bot's
 * notification address.
 *
 * <p>{@link #flowId} is platform-managed (never edited by the owner): null until the first
 * publish, and replaced whenever the questions change (published flows are immutable, so an edit
 * publishes a new flow and deprecates the old one). Disabling keeps the flow so re-enabling is
 * instant; deleting the survey deprecates it.
 */
public record SurveySettings(
    String id,
    String name,
    boolean enabled,
    String triggerCommand,
    String ctaText,
    String headerText,
    String bodyText,
    String flowId,
    String flowScreen,
    List<SurveyQuestion> questions) {

  public static final int MAX_QUESTIONS = 8;

  public SurveySettings {
    if (id == null || id.isBlank()) {
      throw new IllegalArgumentException("survey id must not be blank");
    }
    id = id.trim();
    triggerCommand = normalizeCommand(triggerCommand);
    name = (name == null || name.isBlank()) ? triggerCommand : name.trim();
    ctaText = blankToDefault(ctaText, "Empezar");
    headerText = blankToNull(headerText);
    bodyText = blankToDefault(bodyText, "Nos encantaría conocer tu opinión. ¡Solo te llevará un minuto!");
    flowId = blankToNull(flowId);
    flowScreen = blankToNull(flowScreen);
    questions = questions == null ? List.of() : List.copyOf(questions);
    if (questions.size() > MAX_QUESTIONS) {
      throw new IllegalArgumentException("a survey allows at most " + MAX_QUESTIONS + " questions");
    }
    Set<String> fieldNames = new HashSet<>();
    for (SurveyQuestion question : questions) {
      if (!fieldNames.add(question.fieldName())) {
        throw new IllegalArgumentException(
            "two questions resolve to the same identifier ('" + question.fieldName()
                + "') — reword one of them");
      }
    }
  }

  /** True when the customer text is exactly the trigger command (case-insensitive). */
  public boolean matches(String text) {
    return text != null && text.trim().equalsIgnoreCase(triggerCommand);
  }

  /** True when the survey can actually be sent: enabled and backed by a published flow.
   *  Deliberately NOT named {@code isReady} — this record is persisted as JSON by Jackson, which
   *  would serialize an is-getter as a phantom {@code ready} property and then reject it on read. */
  public boolean ready() {
    return enabled && flowId != null && flowScreen != null;
  }

  /** Copy of these settings pointing at a (newly published) flow. */
  public SurveySettings withFlow(String flowId, String flowScreen) {
    return new SurveySettings(
        id, name, enabled, triggerCommand, ctaText, headerText, bodyText, flowId, flowScreen,
        questions);
  }

  /** Copy of these settings under a different id (used when creating from a client submission). */
  public SurveySettings withId(String id) {
    return new SurveySettings(
        id, name, enabled, triggerCommand, ctaText, headerText, bodyText, flowId, flowScreen,
        questions);
  }

  private static String normalizeCommand(String value) {
    if (value == null || value.isBlank()) {
      return "/encuesta";
    }
    String trimmed = value.trim();
    if (trimmed.contains(" ")) {
      throw new IllegalArgumentException("the trigger command must be a single word, e.g. /encuesta");
    }
    return trimmed;
  }

  private static String blankToNull(String value) {
    return (value == null || value.isBlank()) ? null : value.trim();
  }

  private static String blankToDefault(String value, String fallback) {
    return (value == null || value.isBlank()) ? fallback : value.trim();
  }
}
