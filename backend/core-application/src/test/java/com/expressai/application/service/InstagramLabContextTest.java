package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.AiGateway.PdfKnowledge;
import com.expressai.application.port.out.AiGateway.TextKnowledge;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class InstagramLabContextTest {

  // A Tuesday, 09:00 UTC — Europe/Madrid runs two hours ahead in summer (CEST), so 11:00 local,
  // still Tuesday 2026-08-25.
  private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  @Test
  void a_per_date_override_beats_the_weekly_rotation() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.configureDailyReminder(true, "Europe/Madrid", "reminder", NOW);
    bot.setDailyReminderValues(
        Map.of(DayOfWeek.TUESDAY, "Lasaña"),
        Map.of(LocalDate.of(2026, 8, 25), "Feijoada especial"),
        NOW);

    String context = InstagramLabContext.todayContext(bot, NOW);

    assertThat(context).contains("Feijoada especial");
    assertThat(context).doesNotContain("Lasaña");
  }

  @Test
  void a_bot_with_none_of_the_optional_data_still_produces_a_short_non_null_string() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);

    String context = InstagramLabContext.todayContext(bot, NOW);

    assertThat(context).isNotNull();
    assertThat(context).isNotBlank();
    assertThat(context.length()).isLessThan(80);
  }

  @Test
  void business_material_digests_text_documents_and_capabilities() {
    String material = InstagramLabContext.businessMaterial(
        List.of(
            new TextKnowledge("menu.txt", "Paella de marisco los jueves."),
            new PdfKnowledge("carta.pdf", new byte[] {1, 2, 3})),
        List.of("SURVEYS", "MEAL_PLANNER"));

    assertThat(material).contains("menu.txt");
    assertThat(material).contains("Paella de marisco los jueves.");
    // A PDF with no extracted text has nothing to quote.
    assertThat(material).doesNotContain("carta.pdf");
    assertThat(material).contains("SURVEYS, MEAL_PLANNER");
  }

  @Test
  void business_material_truncates_long_documents_and_caps_the_block() {
    String longText = "x".repeat(3000);
    String material = InstagramLabContext.businessMaterial(
        List.of(
            new TextKnowledge("a.txt", longText),
            new TextKnowledge("b.txt", longText),
            new TextKnowledge("c.txt", longText),
            new TextKnowledge("d.txt", longText)),
        List.of());

    // Each doc is clipped and the block stops growing once the total cap is hit: the fourth
    // document never makes it in.
    assertThat(material.length())
        .isLessThan(InstagramLabContext.MATERIAL_TOTAL_CHARS
            + InstagramLabContext.MATERIAL_PER_DOCUMENT_CHARS);
    assertThat(material).contains("a.txt");
    assertThat(material).doesNotContain("d.txt");
  }

  @Test
  void business_material_is_null_when_the_bot_has_nothing_to_offer() {
    assertThat(InstagramLabContext.businessMaterial(List.of(), List.of())).isNull();
    assertThat(InstagramLabContext.businessMaterial(null, null)).isNull();
  }
}
