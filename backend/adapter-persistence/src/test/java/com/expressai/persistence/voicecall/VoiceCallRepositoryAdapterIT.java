package com.expressai.persistence.voicecall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.VoiceCallRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.User;
import com.expressai.domain.entity.VoiceCall;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.id.VoiceCallId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.conversation.ConversationRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({VoiceCallRepositoryAdapter.class, ConversationRepositoryAdapter.class,
    BotRepositoryAdapter.class, UserRepositoryAdapter.class})
// @DataJpaTest normally wraps each test in a transaction it rolls back afterwards. That would
// hide the seeded bot/conversation rows from VoiceCallRepositoryAdapter#save's own
// REQUIRES_NEW transaction (a suspended, uncommitted outer transaction is invisible to a nested
// one), defeating the exact behaviour under test — so this class opts out and lets everything
// commit for real, like production. Rows are left in the shared Testcontainers instance, which is
// fine: every id here is nanoTime-suffixed like the sibling *IT classes.
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class VoiceCallRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-08-06T09:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired VoiceCallRepository voiceCalls;
  @Autowired ConversationRepository conversations;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private BotId botId;
  private ConversationId conversationId;

  @BeforeEach
  void seedBotAndConversation() {
    UserId ownerId = UserId.of("u_vc_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    botId = BotId.of("b_vc_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Bot", "personality", T0));
    conversationId = ConversationId.of("c_vc_" + System.nanoTime());
    conversations.save(Conversation.start(
        conversationId, botId, WhatsappJid.of("34600000092@s.whatsapp.net"), T0));
  }

  @Test
  void persistsAndReloadsAVoiceCall() {
    VoiceCall call = VoiceCall.record(
        VoiceCallId.of("vc_1"), botId, conversationId, "SCL_persist", "INBOUND", "COMPLETED",
        T0, T0.plusSeconds(90), 90, "cliente: hola", "Preguntó por la carta", T0);

    voiceCalls.save(call);
    VoiceCall reloaded = voiceCalls.findByExternalCallId("SCL_persist").orElseThrow();

    assertThat(reloaded.id()).isEqualTo(VoiceCallId.of("vc_1"));
    assertThat(reloaded.botId()).isEqualTo(botId);
    assertThat(reloaded.conversationId()).isEqualTo(conversationId);
    assertThat(reloaded.externalCallId()).isEqualTo("SCL_persist");
    assertThat(reloaded.durationSeconds()).isEqualTo(90);
    assertThat(reloaded.transcript()).contains("cliente: hola");
  }

  @Test
  void whoPaidForTheCallSurvivesAReloadAndDefaultsToThePlatform() {
    voiceCalls.save(VoiceCall.record(
        VoiceCallId.of("vc_owner"), botId, conversationId, "SCL_owner", "INBOUND", "COMPLETED",
        T0, T0.plusSeconds(60), 60, null, null, T0, com.expressai.domain.enums.PaidBy.OWNER));
    voiceCalls.save(VoiceCall.record(
        VoiceCallId.of("vc_platform"), botId, conversationId, "SCL_platform", "INBOUND",
        "COMPLETED", T0, T0.plusSeconds(60), 60, null, null, T0));

    assertThat(voiceCalls.findByExternalCallId("SCL_owner").orElseThrow().paidBy())
        .isEqualTo(com.expressai.domain.enums.PaidBy.OWNER);
    assertThat(voiceCalls.findByExternalCallId("SCL_platform").orElseThrow().paidBy())
        .isEqualTo(com.expressai.domain.enums.PaidBy.PLATFORM);
  }

  @Test
  void savingADuplicateExternalCallIdThrowsRatherThanSilentlyOverwriting() {
    // F2a: a genuine unique-constraint collision (the sequential version of the concurrent race
    // two racing write-backs would hit) must surface as an exception from save() itself — see
    // VoiceCallRepositoryAdapter's javadoc for why it cannot resolve this internally (Postgres
    // aborts the whole transaction on the violation, so even a lookup query in the same method
    // would fail too). RecordVoiceCallService is what recovers, via a separate, later call.
    VoiceCall first = VoiceCall.record(
        VoiceCallId.of("vc_first"), botId, conversationId, "SCL_dup", "INBOUND", "COMPLETED",
        T0, T0.plusSeconds(90), 90, "hola", "resumen", T0);
    voiceCalls.save(first);

    VoiceCall second = VoiceCall.record(
        VoiceCallId.of("vc_second"), botId, conversationId, "SCL_dup", "INBOUND", "COMPLETED",
        T0, T0.plusSeconds(90), 90, "hola otra vez", "otro resumen", T0);

    assertThatThrownBy(() -> voiceCalls.save(second)).isInstanceOf(RuntimeException.class);

    // The first (winning) row is untouched — the losing insert's own REQUIRES_NEW transaction
    // rolled back without touching it, and a later, separate call succeeds normally.
    assertThat(voiceCalls.findByExternalCallId("SCL_dup").orElseThrow().id())
        .isEqualTo(VoiceCallId.of("vc_first"));
  }
}
