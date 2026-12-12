package com.expressai.web.bot;

import com.expressai.application.port.in.ManageBotSurveyUseCase;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.SurveyQuestion;
import com.expressai.domain.valuetype.SurveySettings;
import com.expressai.web.security.CurrentUser;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The Surveys automation panel: lists, creates, edits and deletes a bot's WhatsApp Flow surveys.
 *  Saving may publish a new flow on the bot's WABA (when the questions changed); deleting retires
 *  the survey's flow. Meta validation problems surface as 400 with Meta's message. Flow ids are
 *  platform-managed and read-only for the client. */
@RestController
@RequestMapping("/api/bots")
public class BotSurveyController {

  private final ManageBotSurveyUseCase manageBotSurvey;

  public BotSurveyController(ManageBotSurveyUseCase manageBotSurvey) {
    this.manageBotSurvey = manageBotSurvey;
  }

  @GetMapping("/{id}/surveys")
  public List<SurveyResponse> listSurveys(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    return manageBotSurvey.list(new ManageBotSurveyUseCase.Query(userId, BotId.of(id)))
        .stream()
        .map(SurveyResponse::from)
        .toList();
  }

  @PostMapping("/{id}/surveys")
  @ResponseStatus(HttpStatus.CREATED)
  public SurveyResponse createSurvey(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestBody SurveySubmission submission) {
    return SurveyResponse.from(manageBotSurvey.create(
        new ManageBotSurveyUseCase.Command(userId, BotId.of(id), submission.toSettings())));
  }

  @PutMapping("/{id}/surveys/{surveyId}")
  public SurveyResponse updateSurvey(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("surveyId") String surveyId,
      @RequestBody SurveySubmission submission) {
    return SurveyResponse.from(manageBotSurvey.update(new ManageBotSurveyUseCase.SurveyCommand(
        userId, BotId.of(id), surveyId, submission.toSettings())));
  }

  @DeleteMapping("/{id}/surveys/{surveyId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteSurvey(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("surveyId") String surveyId) {
    manageBotSurvey.delete(
        new ManageBotSurveyUseCase.SurveyCommand(userId, BotId.of(id), surveyId, null));
  }

  /** Owner-editable fields only — the id and flow id/screen never come from the client (the
   *  placeholder id is replaced server-side). Validation lives in the domain constructors
   *  (IllegalArgumentException → 400). */
  record SurveySubmission(
      String name,
      boolean enabled,
      String triggerCommand,
      String ctaText,
      String headerText,
      String bodyText,
      List<QuestionDto> questions) {

    SurveySettings toSettings() {
      List<SurveyQuestion> parsed =
          questions == null ? List.of() : questions.stream().map(QuestionDto::toDomain).toList();
      return new SurveySettings(
          "pending", name, enabled, triggerCommand, ctaText, headerText, bodyText, null, null,
          parsed);
    }
  }

  record QuestionDto(String label, String type, boolean required, List<String> options) {

    SurveyQuestion toDomain() {
      if (type == null || type.isBlank()) {
        throw new IllegalArgumentException("question type is required");
      }
      SurveyQuestion.Type parsed;
      try {
        parsed = SurveyQuestion.Type.valueOf(type.trim().toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException ex) {
        throw new IllegalArgumentException("unknown question type: " + type);
      }
      return new SurveyQuestion(label, parsed, required, options);
    }

    static QuestionDto from(SurveyQuestion question) {
      return new QuestionDto(
          question.label(), question.type().name(), question.required(), question.options());
    }
  }

  record SurveyResponse(
      String id,
      String name,
      boolean enabled,
      String triggerCommand,
      String ctaText,
      String headerText,
      String bodyText,
      String flowId,
      boolean published,
      List<QuestionDto> questions) {

    static SurveyResponse from(SurveySettings settings) {
      return new SurveyResponse(
          settings.id(),
          settings.name(),
          settings.enabled(),
          settings.triggerCommand(),
          settings.ctaText(),
          settings.headerText(),
          settings.bodyText(),
          settings.flowId(),
          settings.flowId() != null,
          settings.questions().stream().map(QuestionDto::from).toList());
    }
  }
}
