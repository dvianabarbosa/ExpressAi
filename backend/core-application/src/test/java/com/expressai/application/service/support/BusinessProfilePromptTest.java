package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BusinessProfile;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class BusinessProfilePromptTest {

  private static final Instant NOW = Instant.parse("2026-09-03T10:00:00Z");

  private static Bot bot(BusinessProfile profile) {
    Bot bot = Bot.create(BotId.of("b"), UserId.of("u"), "Casa Ejemplo", "p", NOW);
    bot.setBusinessProfile(profile, NOW);
    return bot;
  }

  @Test
  void anEmptyProfileRendersNothing() {
    assertThat(BusinessProfilePrompt.render(bot(BusinessProfile.EMPTY))).isNull();
    assertThat(BusinessProfilePrompt.renderSpoken(bot(BusinessProfile.EMPTY))).isNull();
  }

  @Test
  void rendersEveryFilledLineAndTheAddressOnOneLine() {
    String out = BusinessProfilePrompt.render(bot(new BusinessProfile("https://ana.example",
        "Meal prep delivered in Castelló", "C/ Major 12", "Castelló de la Plana", "12001",
        "+34964123456", "ana", "https://maps.app.goo.gl/x")));
    assertThat(out).startsWith("BUSINESS PROFILE (authoritative facts about the business you represent):");
    assertThat(out).contains("- name: Casa Ejemplo");
    assertThat(out).contains("- what we do: Meal prep delivered in Castelló");
    assertThat(out).contains("- address: C/ Major 12, 12001 Castelló de la Plana");
    assertThat(out).contains("- website: https://ana.example");
    assertThat(out).contains("- instagram: @ana");
    assertThat(out).contains("- directions: https://maps.app.goo.gl/x");
    assertThat(out).contains("- phone for calls: +34964123456 — give it ONLY if the customer explicitly asks");
  }

  @Test
  void omitsEmptyLinesAndThePhoneRuleWithoutAPhone() {
    String out = BusinessProfilePrompt.render(bot(new BusinessProfile(null, null, null,
        "Castelló", null, null, null, null)));
    assertThat(out).contains("- address: Castelló");
    assertThat(out).doesNotContain("website").doesNotContain("phone").doesNotContain("instagram");
  }

  @Test
  void spokenVariantSkipsLinksAndHandles() {
    String out = BusinessProfilePrompt.renderSpoken(bot(new BusinessProfile("https://ana.example",
        "Meal prep", "C/ Major 12", "Castelló", "12001", "+34964123456", "ana", "https://maps.app.goo.gl/x")));
    assertThat(out).contains("- what we do: Meal prep");
    assertThat(out).contains("- address: C/ Major 12, 12001 Castelló");
    assertThat(out).contains("- phone for calls: +34964123456");
    assertThat(out).doesNotContain("instagram").doesNotContain("directions").doesNotContain("website");
  }
}
