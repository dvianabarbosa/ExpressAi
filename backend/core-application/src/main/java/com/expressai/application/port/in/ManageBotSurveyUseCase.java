package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.SurveySettings;
import java.util.List;
import java.util.Objects;

/** Lists, creates, edits and deletes a bot's WhatsApp Flow surveys (the Surveys automation panel).
 *  Saving owns the flow lifecycle: when a survey's questions change, the platform generates the
 *  Flow JSON, publishes a new flow on the bot's WABA and deprecates the previous one — the owner
 *  never touches WhatsApp Manager. Deleting a survey deprecates its flow. The submitted
 *  {@link SurveySettings} carries no flow id; that is platform-managed. */
public interface ManageBotSurveyUseCase {

  List<SurveySettings> list(Query query);

  /** Adds a new survey (the submission's id is replaced with a platform-generated one). */
  SurveySettings create(Command command);

  /** Edits an existing survey; {@code surveyId} names it, the submission carries the new values. */
  SurveySettings update(SurveyCommand command);

  void delete(SurveyCommand command);

  record Query(UserId requesterId, BotId botId) {

    public Query {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }

  record Command(UserId requesterId, BotId botId, SurveySettings settings) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      Objects.requireNonNull(settings, "settings");
    }
  }

  /** Targets one existing survey. {@code settings} is null for {@link #delete}. */
  record SurveyCommand(UserId requesterId, BotId botId, String surveyId, SurveySettings settings) {

    public SurveyCommand {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      if (surveyId == null || surveyId.isBlank()) {
        throw new IllegalArgumentException("surveyId must not be blank");
      }
    }
  }
}
