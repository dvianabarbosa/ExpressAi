package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerConversationEvent;
import com.expressai.domain.entity.OwnerConversationEvent.Kind;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class OwnerConversationAlertsTest {

  private static final Instant NOW = Instant.parse("2026-09-01T10:12:00Z");
  private static final BotId BOT_ID = BotId.of("b-1");

  private static Bot bot(String language) {
    Bot bot = Bot.create(BOT_ID, UserId.of("u-1"), "Ana", "p", NOW.minusSeconds(1000));
    if (!"es".equals(language)) {
      bot.setLanguage(language, NOW.minusSeconds(1000));
    }
    return bot;
  }

  private static OwnerConversationEvent event(String id, String conv, Kind kind, String label,
      String snippet, int orders, Instant previousVisit, Instant at) {
    return OwnerConversationEvent.pending(id, BOT_ID, ConversationId.of(conv), kind, label,
        snippet, orders, previousVisit, at);
  }

  @Test
  void snippetCollapsesWhitespaceStripsControlsAndCapsAt160() {
    assertThat(OwnerConversationAlerts.snippet("  hola\n\tque   tal  ")).isEqualTo("hola que tal");
    assertThat(OwnerConversationAlerts.snippet("x".repeat(500))).hasSize(160);
    assertThat(OwnerConversationAlerts.snippet(null)).isEmpty();

    // 159 ASCII chars + 1 emoji (U+1F600, 160 code points total) fits
    String input159PlusEmoji = "x".repeat(159) + "😀";
    String result159PlusEmoji = OwnerConversationAlerts.snippet(input159PlusEmoji);
    assertThat(result159PlusEmoji).isEqualTo(input159PlusEmoji);

    // 160 ASCII chars + 1 emoji (161 code points) truncates to 160 code points
    String input160PlusEmoji = "x".repeat(160) + "😀";
    String result160PlusEmoji = OwnerConversationAlerts.snippet(input160PlusEmoji);
    assertThat(result160PlusEmoji).isEqualTo("x".repeat(160));
    assertThat(result160PlusEmoji.codePointCount(0, result160PlusEmoji.length())).isEqualTo(160);
    assertThat(Character.isSurrogate(result160PlusEmoji.charAt(result160PlusEmoji.length() - 1))).isFalse();
  }

  @Test
  void contactLabelPrefersNameThenDisplayPhoneThenDigits() {
    Conversation c = Conversation.start(ConversationId.of("c-1"), BOT_ID,
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW);
    assertThat(OwnerConversationAlerts.contactLabel(c)).isEqualTo("34600111222");
    c.updateDisplayPhone("Marta M.", NOW);
    assertThat(OwnerConversationAlerts.contactLabel(c)).isEqualTo("Marta M.");
    c.updateContactName("Marta", NOW);
    assertThat(OwnerConversationAlerts.contactLabel(c)).isEqualTo("Marta");
  }

  @Test
  void spanishDigestRendersOneLinePerKindWithTheTimeSpan() {
    List<OwnerConversationEvent> events = List.of(
        event("e1", "c-1", Kind.NEW_CUSTOMER, "Marta", "A que hora abris los sabados?", 0,
            null, NOW.minusSeconds(600)),
        event("e2", "c-2", Kind.RETURNING, "34600222333", "Teneis menu del viernes?", 3,
            NOW.minusSeconds(12L * 86400), NOW.minusSeconds(300)),
        event("e3", "c-3", Kind.HANDOFF, "Luis", "quiere hablar con una persona", 1,
            NOW.minusSeconds(3600), NOW.minusSeconds(60)));

    String text = OwnerConversationAlerts.digest(bot("es"), events, NOW);

    assertThat(text).startsWith("💬 Actividad con clientes (últimos 10 min):");
    assertThat(text).contains("🆕 Marta — «A que hora abris los sabados?»");
    assertThat(text).contains(
        "🔁 34600222333 (3 pedidos, última visita hace 12 d) — «Teneis menu del viernes?»");
    assertThat(text).contains("🙋 Luis necesita a una persona — el bot está en pausa en ese chat");
    assertThat(text).endsWith("Pregúntame por cualquiera de ellos.");
  }

  @Test
  void englishDigestUsesEnglishCopy() {
    List<OwnerConversationEvent> events = List.of(
        event("e1", "c-1", Kind.RETURNING, "Marta", "opening hours?", 1,
            NOW.minusSeconds(2L * 86400), NOW.minusSeconds(120)));
    String text = OwnerConversationAlerts.digest(bot("en"), events, NOW);
    assertThat(text).startsWith("💬 Customer activity (last 2 min):");
    assertThat(text).contains("🔁 Marta (1 order, last seen 2 d ago) — \"opening hours?\"");
    assertThat(text).endsWith("Ask me about any of them.");
  }

  @Test
  void aHandoffOnAThreadThatAlsoVisitedRendersOnlyTheHandoffLine() {
    List<OwnerConversationEvent> events = List.of(
        event("e1", "c-1", Kind.NEW_CUSTOMER, "Luis", "hola", 0, null, NOW.minusSeconds(200)),
        event("e2", "c-1", Kind.HANDOFF, "Luis", "quiere una persona", 0, null,
            NOW.minusSeconds(100)));
    String text = OwnerConversationAlerts.digest(bot("es"), events, NOW);
    assertThat(text).contains("🙋 Luis");
    assertThat(text).doesNotContain("🆕");
  }

  @Test
  void digestCapsAtEightLinesAndCountsTheRest() {
    List<OwnerConversationEvent> events = new ArrayList<>();
    for (int i = 0; i < 11; i++) {
      events.add(event("e" + i, "c-" + i, Kind.NEW_CUSTOMER, "C" + i, "hola", 0, null,
          NOW.minusSeconds(100 - i)));
    }
    String text = OwnerConversationAlerts.digest(bot("es"), events, NOW);
    assertThat(text.lines().filter(l -> l.startsWith("🆕")).count()).isEqualTo(8);
    assertThat(text).contains("…y 3 más.");
  }

  @Test
  void templateParamsAreDistinctConversationsNewAndHandoffs() {
    List<OwnerConversationEvent> events = List.of(
        event("e1", "c-1", Kind.NEW_CUSTOMER, "A", "x", 0, null, NOW),
        event("e2", "c-1", Kind.HANDOFF, "A", "x", 0, null, NOW),
        event("e3", "c-2", Kind.RETURNING, "B", "y", 2, NOW, NOW),
        event("e4", "c-3", Kind.NEW_CUSTOMER, "C", "z", 0, null, NOW));
    assertThat(OwnerConversationAlerts.templateParams(events)).containsExactly("3", "2", "1");
  }

  @Test
  void mutedContactLineIsLabelledAndCountsInNoTemplateParam() {
    Bot bot = Bot.create(BotId.of("b-1"), UserId.of("u-1"), "Ana", "p", NOW);
    OwnerConversationEvent e = OwnerConversationEvent.pending("e-1", bot.id(),
        ConversationId.of("c-1"), Kind.MUTED_CONTACT, "Mamá", "Hola hijo", 0, null,
        NOW.minusSeconds(120));

    String digest = OwnerConversationAlerts.digest(bot, List.of(e), NOW);

    assertThat(digest).contains("🔇 Mamá (contacto silenciado) — «Hola hijo»");
    assertThat(OwnerConversationAlerts.templateParams(List.of(e)))
        .containsExactly("1", "0", "0");
  }

  @Test
  void templateBodyHasThreePlaceholdersInBothLanguages() {
    assertThat(OwnerConversationAlerts.templateBody("es"))
        .contains("{{1}}").contains("{{2}}").contains("{{3}}").contains("Escríbeme");
    assertThat(OwnerConversationAlerts.templateBody("en"))
        .contains("{{1}}").contains("{{2}}").contains("{{3}}").contains("Message me");
    assertThat(OwnerConversationAlerts.templateExamples()).hasSize(3);
  }
}
