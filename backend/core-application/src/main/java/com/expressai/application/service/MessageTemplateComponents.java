package com.expressai.application.service;

import com.expressai.application.port.in.ButtonActionInput;
import com.expressai.application.port.out.WhatsappTemplateGateway.Component;
import com.expressai.domain.entity.TemplateButtonAction;
import com.expressai.domain.enums.ButtonActionType;
import com.expressai.domain.id.BotId;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shared assembly + validation of a template's HEADER/BODY/FOOTER components and its quick-reply
 *  button labels, used by both create and edit so the two paths apply identical Meta rules. */
final class MessageTemplateComponents {

  private MessageTemplateComponents() {}

  /** Matches positional template variables like {@code {{1}}}. */
  private static final Pattern VARIABLE = Pattern.compile("\\{\\{\\s*(\\d+)\\s*\\}\\}");

  /** Meta rejects a body that begins with a variable... */
  private static final Pattern STARTS_WITH_VARIABLE =
      Pattern.compile("^\\s*\\{\\{\\s*\\d+\\s*\\}\\}");

  /** ...or ends with one — trailing whitespace/punctuation still counts as "at the end". */
  private static final Pattern ENDS_WITH_VARIABLE =
      Pattern.compile("\\{\\{\\s*\\d+\\s*\\}\\}[\\s\\p{Punct}]*$");

  /** Builds the ordered component list (optional text or image header, required body, optional
   *  footer), validating the body and that an example is supplied for each {@code {{n}}}.
   *  {@code headerImageHandle} is the Meta resumable-upload handle for an IMAGE header; it is
   *  mutually exclusive with {@code headerText}. */
  static List<Component> build(
      String bodyText, String headerText, String footerText, List<String> bodyExamples,
      String headerImageHandle) {
    if (bodyText == null || bodyText.isBlank()) {
      throw new IllegalArgumentException("body text is required");
    }
    if (headerImageHandle != null && headerText != null && !headerText.isBlank()) {
      throw new IllegalArgumentException("a template header is either text or an image, not both");
    }
    String body = bodyText.trim();
    if (STARTS_WITH_VARIABLE.matcher(body).find() || ENDS_WITH_VARIABLE.matcher(body).find()) {
      throw new IllegalArgumentException(
          "a variable cannot be at the start or end of the body — add text around {{1}}/{{2}}");
    }
    int variableCount = highestVariableIndex(body);
    List<String> examples = bodyExamples == null ? List.of() : bodyExamples;
    if (variableCount > 0 && examples.size() < variableCount) {
      throw new IllegalArgumentException(
          "provide an example value for each body variable ({{1}}..{{" + variableCount + "}})");
    }

    List<Component> components = new ArrayList<>();
    if (headerImageHandle != null) {
      components.add(Component.imageHeader(headerImageHandle));
    } else if (headerText != null && !headerText.isBlank()) {
      components.add(Component.textHeader(headerText.trim()));
    }
    components.add(variableCount > 0
        ? Component.body(body, examples.subList(0, variableCount))
        : Component.body(body));
    if (footerText != null && !footerText.isBlank()) {
      components.add(Component.footer(footerText.trim()));
    }
    return components;
  }

  /** Trims and validates quick-reply button labels (max 3, each a non-blank label ≤25 chars). */
  static List<String> normalizeButtons(List<String> buttons) {
    if (buttons == null || buttons.isEmpty()) {
      return List.of();
    }
    if (buttons.size() > 3) {
      throw new IllegalArgumentException("a template may have at most 3 quick-reply buttons");
    }
    List<String> out = new ArrayList<>(buttons.size());
    for (String label : buttons) {
      String trimmed = label == null ? "" : label.trim();
      if (trimmed.isBlank()) {
        throw new IllegalArgumentException("quick-reply button label must not be blank");
      }
      if (trimmed.length() > 25) {
        throw new IllegalArgumentException(
            "quick-reply button label must be at most 25 characters: " + trimmed);
      }
      out.add(trimmed);
    }
    return out;
  }

  /** Converts the editor's index-aligned button actions into domain bindings, dropping AI/empty
   *  entries (those are the default and aren't persisted). The list index is the button index. */
  static List<TemplateButtonAction> toBindings(
      BotId botId, String templateName, List<ButtonActionInput> inputs) {
    List<TemplateButtonAction> out = new ArrayList<>();
    if (inputs == null) {
      return out;
    }
    for (int i = 0; i < inputs.size(); i++) {
      ButtonActionInput in = inputs.get(i);
      if (in == null || in.type() == null || in.type() == ButtonActionType.AI) {
        continue;
      }
      out.add(new TemplateButtonAction(botId, templateName, i, in.type(), in.param()));
    }
    return out;
  }

  /** Highest variable index used in the text, e.g. 2 for "Hi {{1}}, your {{2}}". 0 = no variables. */
  private static int highestVariableIndex(String text) {
    Matcher m = VARIABLE.matcher(text);
    int max = 0;
    while (m.find()) {
      max = Math.max(max, Integer.parseInt(m.group(1)));
    }
    return max;
  }
}
