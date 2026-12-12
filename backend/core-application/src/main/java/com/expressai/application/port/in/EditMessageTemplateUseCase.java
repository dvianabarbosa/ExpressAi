package com.expressai.application.port.in;

import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateCategory;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;

/** Edits an existing WhatsApp template in place (keyed by Meta's template id). The template's name
 *  and language are immutable, so they are not part of the edit — only the body/header/footer,
 *  category, examples and quick-reply buttons. The edit re-enters Meta review while the previously
 *  approved version keeps sending. */
public interface EditMessageTemplateUseCase {

  void edit(Command command);

  /** {@code headerImageKey} replaces the header image with a freshly-staged upload;
   *  {@code keepHeaderImage} re-submits the already-stored image (an edit must resend the full
   *  component set, and an IMAGE header always needs a fresh upload handle). Setting neither while
   *  also leaving {@code headerText} blank removes the header. */
  record Command(
      UserId requesterId,
      BotId botId,
      String templateId,
      String templateName,
      TemplateCategory category,
      String bodyText,
      String headerText,
      String footerText,
      List<String> bodyExamples,
      List<String> quickReplyButtons,
      List<ButtonActionInput> buttonActions,
      String headerImageKey,
      boolean keepHeaderImage) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      if (templateId == null || templateId.isBlank()) {
        throw new IllegalArgumentException("templateId is required");
      }
      if (templateName == null || templateName.isBlank()) {
        throw new IllegalArgumentException("templateName is required");
      }
      bodyExamples = bodyExamples == null ? List.of() : List.copyOf(bodyExamples);
      quickReplyButtons = quickReplyButtons == null ? List.of() : List.copyOf(quickReplyButtons);
      buttonActions = buttonActions == null ? List.of() : List.copyOf(buttonActions);
    }

    public Command(
        UserId requesterId,
        BotId botId,
        String templateId,
        String templateName,
        TemplateCategory category,
        String bodyText,
        String headerText,
        String footerText,
        List<String> bodyExamples,
        List<String> quickReplyButtons,
        List<ButtonActionInput> buttonActions) {
      this(requesterId, botId, templateId, templateName, category, bodyText, headerText,
          footerText, bodyExamples, quickReplyButtons, buttonActions, null, false);
    }
  }
}
