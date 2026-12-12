package com.expressai.persistence.bot;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.valuetype.ReferralCampaignSettings;
import com.expressai.domain.valuetype.SurveyQuestion;
import com.expressai.domain.valuetype.SurveySettings;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Guards the JSONB columns' Jackson round-trip. Hibernate's format mapper serializes these value
 * types with a default {@link ObjectMapper} and rejects unknown properties on read — so a helper
 * method with a getter-looking name (e.g. {@code isReady()}) silently poisons every stored row:
 * it is serialized as a phantom property that then fails deserialization of the whole bot.
 * (This exact bug shipped once: {@code SurveySettings.isReady()} → {@code "ready"} in prod rows.)
 */
class BotJsonColumnRoundTripTest {

  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  void surveySettingsSurviveTheJsonbRoundTrip() throws Exception {
    SurveySettings settings = new SurveySettings(
        "sv-1", "Encuesta producto", true, "/opinion", "Empezar", "Tu opinión",
        "Cuéntanos qué tal", "FLOW_1", "SURVEY",
        List.of(
            new SurveyQuestion("¿Cómo valoras el servicio?", SurveyQuestion.Type.SINGLE_CHOICE,
                true, List.of("Muy bueno", "Normal", "Malo")),
            new SurveyQuestion("¿Algo que mejorar?", SurveyQuestion.Type.TEXT, false, null)));

    String json = mapper.writeValueAsString(settings);
    SurveySettings back = mapper.readValue(json, SurveySettings.class);

    assertThat(back).isEqualTo(settings);
    // The serialized form must contain record components only — a phantom property here means a
    // helper method leaked into the JSON and every persisted bot row will fail to load.
    assertThat(mapper.readTree(json).fieldNames()).toIterable().containsExactlyInAnyOrder(
        "id", "name", "enabled", "triggerCommand", "ctaText", "headerText", "bodyText", "flowId",
        "flowScreen", "questions");
  }

  @Test
  void referralCampaignSettingsSurviveTheJsonbRoundTrip() throws Exception {
    ReferralCampaignSettings settings = new ReferralCampaignSettings(
        true, 10, 10, 10, 25, "referral_reward", true, 10, "menú gratis", "+34", "monday_reward");

    String json = mapper.writeValueAsString(settings);

    assertThat(mapper.readValue(json, ReferralCampaignSettings.class)).isEqualTo(settings);
  }
}
