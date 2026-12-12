package com.expressai.application.port.in;

import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateCategory;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;

/** Creates a WhatsApp message template on the bot's WABA. The bot must have a WABA id configured. */
public interface CreateMessageTemplateUseCase {

  TemplateSummary create(Command command);

  /** Header and footer are optional; body is required, except for an AUTHENTICATION template: Meta
   *  writes its body, so only {@code codeExpirationMinutes} (1-90, default 10), {@code
   *  otpButtonText} (default "Copiar código"/"Copy code") and {@code addSecurityRecommendation}
   *  (default true) are taken, and the text fields must be empty. Variables are written inline in the text as
   *  {@code {{1}}}, {@code {{2}}}, … and {@code bodyExamples} supplies a sample value for each, in
   *  order (Meta requires examples for variables, or it rejects the template as INVALID_FORMAT).
   *  {@code headerImageKey} is the storage key returned by
   *  {@link UploadTemplateHeaderImageUseCase} for an IMAGE header — mutually exclusive with
   *  {@code headerText}. */
  record Command(
      UserId requesterId,
      BotId botId,
      String name,
      String language,
      TemplateCategory category,
      String bodyText,
      String headerText,
      String footerText,
      List<String> bodyExamples,
      List<String> quickReplyButtons,
      List<ButtonActionInput> buttonActions,
      String headerImageKey,
      Integer codeExpirationMinutes,
      String otpButtonText,
      Boolean addSecurityRecommendation) {

    /** Without the Authentication settings (every category but AUTHENTICATION). */
    public Command(
        UserId requesterId,
        BotId botId,
        String name,
        String language,
        TemplateCategory category,
        String bodyText,
        String headerText,
        String footerText,
        List<String> bodyExamples,
        List<String> quickReplyButtons,
        List<ButtonActionInput> buttonActions,
        String headerImageKey) {
      this(requesterId, botId, name, language, category, bodyText, headerText, footerText,
          bodyExamples, quickReplyButtons, buttonActions, headerImageKey, null, null, null);
    }

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      bodyExamples = bodyExamples == null ? List.of() : List.copyOf(bodyExamples);
      quickReplyButtons = quickReplyButtons == null ? List.of() : List.copyOf(quickReplyButtons);
      buttonActions = buttonActions == null ? List.of() : List.copyOf(buttonActions);
    }

    public Command(
        UserId requesterId,
        BotId botId,
        String name,
        String language,
        TemplateCategory category,
        String bodyText,
        String headerText,
        String footerText,
        List<String> bodyExamples,
        List<String> quickReplyButtons,
        List<ButtonActionInput> buttonActions) {
      this(requesterId, botId, name, language, category, bodyText, headerText, footerText,
          bodyExamples, quickReplyButtons, buttonActions, null);
    }

    public Command(
        UserId requesterId,
        BotId botId,
        String name,
        String language,
        TemplateCategory category,
        String bodyText,
        String headerText,
        String footerText,
        List<String> bodyExamples) {
      this(requesterId, botId, name, language, category, bodyText, headerText, footerText,
          bodyExamples, List.of(), List.of(), null);
    }
  }
}
