package com.expressai.application.port.out;

import com.expressai.domain.valuetype.SurveyQuestion;
import java.util.List;

/**
 * Outbound port for WhatsApp Flow <em>management</em> on the WhatsApp Business Account: creating,
 * publishing and deprecating flows ({@code POST /<waba-id>/flows}, {@code POST /<flow-id>/deprecate}).
 *
 * <p>Kept separate from {@link WhatsappGateway} for the same reason as
 * {@link WhatsappTemplateGateway}: management is keyed on the <strong>WABA id</strong> and uses the
 * {@code whatsapp_business_management} permission; <em>sending</em> a flow is a messaging concern
 * and stays on {@link WhatsappGateway#sendFlow}.
 *
 * <p>The adapter owns the Flow JSON wire format: callers hand over the survey questions and get
 * back a published flow. Surveys are static (navigate-only) flows, so no endpoint or encryption
 * key setup is involved.
 */
public interface WhatsappFlowGateway {

  /** Generates the Flow JSON for the questions, creates the flow on the WABA and publishes it in
   *  the same call. Published flows are immutable — replacing a survey means publishing a new flow
   *  and deprecating the old one. Throws {@code IllegalArgumentException} carrying Meta's
   *  validation message when the flow is rejected. */
  PublishedFlow publishSurveyFlow(PublishSurveyFlowCommand command);

  /** Marks a published flow deprecated (no longer sendable). Used to retire the previous version
   *  of a survey after its replacement is live. */
  void deprecateFlow(String flowId);

  /** @param name the flow's internal name in WhatsApp Manager (unique-ish, not user-visible);
   *  @param screenTitle the title of the single survey screen; @param submitLabel the footer
   *  button label; @param language ISO code ("es"/"en") picking the generic input labels. */
  record PublishSurveyFlowCommand(
      String wabaId,
      String name,
      String screenTitle,
      String submitLabel,
      String language,
      List<SurveyQuestion> questions) {

    public PublishSurveyFlowCommand {
      questions = questions == null ? List.of() : List.copyOf(questions);
      if (questions.isEmpty()) {
        throw new IllegalArgumentException("a survey flow needs at least one question");
      }
    }
  }

  /** @param screen the entry screen id to pass when sending the flow. */
  record PublishedFlow(String id, String screen) {}
}
