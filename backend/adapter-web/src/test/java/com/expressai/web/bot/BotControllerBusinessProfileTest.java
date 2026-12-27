package com.expressai.web.bot;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.valuetype.BusinessProfile;
import com.expressai.web.bot.BotDtos.UpdateBotRequest;
import org.junit.jupiter.api.Test;

class BotControllerBusinessProfileTest {

  private static UpdateBotRequest request(String website, String city, String phone) {
    return new UpdateBotRequest(null, null, null, null, null, null, null, null, null, null,
        null, null, null, null, null,
        website, null, null, city, null, phone, null, null, null, null, null, null);
  }

  @Test
  void absentFieldsKeepTheCurrentProfile() {
    BusinessProfile current = new BusinessProfile("https://ana.example", "Meal prep", null,
        "Castelló", null, "+34964123456", "ana", null);
    BusinessProfile merged = com.expressai.application.service.support.ManagerSettings.merge(current,
        BotController.businessFields(request(null, "Valencia", null)));
    assertThat(merged.website()).isEqualTo("https://ana.example");
    assertThat(merged.city()).isEqualTo("Valencia");
    assertThat(merged.phone()).isEqualTo("+34964123456");
  }

  @Test
  void emptyStringClearsAField() {
    BusinessProfile current = new BusinessProfile("https://ana.example", null, null, null, null,
        "+34964123456", null, null);
    BusinessProfile merged = com.expressai.application.service.support.ManagerSettings.merge(current,
        BotController.businessFields(request("", null, "")));
    assertThat(merged.website()).isNull();
    assertThat(merged.phone()).isNull();
  }

  @Test
  void aRequestWithoutBusinessFieldsIsNotAProfileUpdate() {
    assertThat(BotController.hasBusinessField(request(null, null, null))).isFalse();
    assertThat(BotController.hasBusinessField(request(null, "", null))).isTrue();
  }
}
