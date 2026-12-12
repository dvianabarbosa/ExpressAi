package com.expressai.web.template;

import com.expressai.application.port.in.ListMessageTemplatesUseCase.MessageTemplateView;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateCategory;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.domain.entity.TemplateButtonAction;
import com.expressai.domain.enums.ButtonActionType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.List;

public final class TemplateDtos {

  private TemplateDtos() {}

  /** A quick-reply button's bound action. In create/edit requests this is index-aligned with
   *  {@code quickReplyButtons}; in responses it's index-aligned with the template's buttons. */
  public record ButtonActionDto(ButtonActionType type, Integer param) {}

  /** {@code headerImageKey} is the storage key returned by the header-image upload endpoint,
   *  turning the header into an IMAGE header — mutually exclusive with {@code headerText}. */
  public record CreateTemplateRequest(
      @NotBlank String name,
      @NotBlank String language,
      @NotNull TemplateCategory category,
      String bodyText,
      String headerText,
      String footerText,
      List<String> bodyExamples,
      List<String> quickReplyButtons,
      List<ButtonActionDto> buttonActions,
      String headerImageKey,
      Integer codeExpirationMinutes,
      String otpButtonText,
      Boolean addSecurityRecommendation) {}

  /** Edit of an existing template. Name/language are immutable; {@code templateName} is sent so the
   *  server can key the button-action bindings. {@code headerImageKey} replaces the header image
   *  with a newly-staged upload; {@code keepHeaderImage} re-submits the stored one unchanged. */
  public record EditTemplateRequest(
      @NotBlank String templateName,
      @NotNull TemplateCategory category,
      @NotBlank String bodyText,
      String headerText,
      String footerText,
      List<String> bodyExamples,
      List<String> quickReplyButtons,
      List<ButtonActionDto> buttonActions,
      String headerImageKey,
      Boolean keepHeaderImage) {}

  public record HeaderImageUploadResponse(String key) {}

  /** {@code headerFormat} is {@code TEXT}/{@code IMAGE}/null; {@code hasHeaderImage} says whether
   *  the platform holds the stored image (renderable via the header-image endpoint and reusable
   *  on edit). */
  public record TemplateResponse(
      String id, String name, String status, String category, String language,
      int headerParamCount, int bodyParamCount, String bodyText,
      List<String> quickReplyButtons, int unsubscribeButtonIndex,
      String headerText, String footerText, List<String> bodyExamples,
      List<ButtonActionDto> buttonActions, String headerFormat, boolean hasHeaderImage) {

    public static TemplateResponse from(TemplateSummary t) {
      return from(t, List.of(), false);
    }

    public static TemplateResponse from(MessageTemplateView view) {
      return from(view.summary(), view.buttonActions(), view.hasHeaderImage());
    }

    private static TemplateResponse from(
        TemplateSummary t, List<TemplateButtonAction> bindings, boolean hasHeaderImage) {
      // Index-align the actions with the template's buttons (default AI = let the model handle it).
      int n = t.quickReplyButtons().size();
      List<ButtonActionDto> actions = new ArrayList<>(n);
      for (int i = 0; i < n; i++) {
        actions.add(new ButtonActionDto(ButtonActionType.AI, null));
      }
      for (TemplateButtonAction b : bindings) {
        if (b.buttonIndex() >= 0 && b.buttonIndex() < n) {
          actions.set(b.buttonIndex(), new ButtonActionDto(b.type(), b.param()));
        }
      }
      return new TemplateResponse(
          t.id(), t.name(), t.status(), t.category(), t.language(),
          t.headerParamCount(), t.bodyParamCount(), t.bodyText(),
          t.quickReplyButtons(), t.unsubscribeButtonIndex(),
          t.headerText(), t.footerText(), t.bodyExamples(), actions,
          t.headerFormat(), hasHeaderImage);
    }
  }
}
