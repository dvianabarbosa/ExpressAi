package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.BotContactsUseCase;
import com.expressai.application.port.in.BotContactsUseCase.PhoneSyncResult;
import com.expressai.application.port.out.BotContactRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.CoexistenceSyncException;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.WhatsappCoexistenceGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotContact;
import com.expressai.domain.entity.BotContact.Source;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BotContactsServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-09T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final E164Phone PHONE = E164Phone.of("+34600111222");
  private static final WhatsappJid JID = WhatsappJid.of("34600111222@s.whatsapp.net");

  @Mock private BotRepository bots;
  @Mock private BotContactRepository contacts;
  @Mock private ConversationRepository conversations;
  @Mock private WhatsappCoexistenceGateway coexistence;
  @Mock private Clock clock;

  private BotContactsUseCase useCase;
  private Bot bot;

  @BeforeEach
  void setUp() {
    useCase = new BotContactsService(bots, contacts, conversations, coexistence, clock);
    bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW.minusSeconds(86400));
    bot.attachWhatsappPhoneNumber("PNID_1", "+34999000111", NOW.minusSeconds(86400));
    // lenient: not every test reaches these (ownership refusals, validation errors).
    lenient().when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    lenient().when(clock.now()).thenReturn(NOW);
  }

  @Test
  void addCreatesAMutedManualRowAndPausesAnExistingThread() {
    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.empty());
    when(contacts.countByBotId(BOT_ID)).thenReturn(3);
    Conversation thread = Conversation.start(ConversationId.of("c-1"), BOT_ID, JID, NOW.minusSeconds(60));
    when(conversations.findByBotIdAndJid(BOT_ID, JID)).thenReturn(Optional.of(thread));

    BotContact added = useCase.add(OWNER, BOT_ID, "+34 600 111 222", " Mamá ");

    assertThat(added.phone()).isEqualTo(PHONE);
    assertThat(added.name()).isEqualTo("Mamá");
    assertThat(added.source()).isEqualTo(Source.MANUAL);
    assertThat(added.muted()).isTrue();
    verify(contacts).save(added);
    assertThat(thread.isPausedByContact()).isTrue();
    verify(conversations).save(thread);
  }

  @Test
  void addRejectsBadPhoneOwnNumberAndAdminNumber() {
    assertThatThrownBy(() -> useCase.add(OWNER, BOT_ID, "abc", null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> useCase.add(OWNER, BOT_ID, "+34999000111", null))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("own number");
    bot.linkAdminPhone("34600111222", NOW);
    assertThatThrownBy(() -> useCase.add(OWNER, BOT_ID, "+34600111222", null))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("admin");
    verify(contacts, never()).save(any());
  }

  @Test
  void addConflictsOnDuplicateAndOnTheCap() {
    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.of(
        BotContact.create(BOT_ID, PHONE, null, Source.PHONE, true, NOW)));
    assertThatThrownBy(() -> useCase.add(OWNER, BOT_ID, "+34600111222", null))
        .isInstanceOf(IllegalStateException.class);

    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.empty());
    when(contacts.countByBotId(BOT_ID)).thenReturn(BotContact.MAX_PER_BOT);
    assertThatThrownBy(() -> useCase.add(OWNER, BOT_ID, "+34600111222", null))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("2000");
  }

  @Test
  void unmuteResumesAContactPausedThreadButNotAHandoffPause() {
    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.of(
        BotContact.create(BOT_ID, PHONE, "Mamá", Source.PHONE, true, NOW.minusSeconds(100))));
    Conversation thread = Conversation.start(ConversationId.of("c-1"), BOT_ID, JID, NOW.minusSeconds(60));
    thread.pauseForContact(NOW.minusSeconds(30));
    when(conversations.findByBotIdAndJid(BOT_ID, JID)).thenReturn(Optional.of(thread));

    BotContact updated = useCase.update(OWNER, BOT_ID, "+34600111222", false, null);

    assertThat(updated.muted()).isFalse();
    assertThat(updated.name()).isEqualTo("Mamá");
    assertThat(thread.isBotPaused()).isFalse();
    verify(conversations).save(thread);

    // A thread paused by a handoff (flag not set) is the operator's business, not ours.
    Conversation handoff = Conversation.start(ConversationId.of("c-2"), BOT_ID, JID, NOW.minusSeconds(60));
    handoff.pauseBot(NOW.minusSeconds(30));
    when(conversations.findByBotIdAndJid(BOT_ID, JID)).thenReturn(Optional.of(handoff));
    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.of(
        BotContact.create(BOT_ID, PHONE, "Mamá", Source.PHONE, true, NOW.minusSeconds(100))));
    useCase.update(OWNER, BOT_ID, "+34600111222", false, null);
    assertThat(handoff.isBotPaused()).isTrue();
  }

  @Test
  void updateRenamesWithoutTouchingMutedAndBlankClears() {
    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.of(
        BotContact.create(BOT_ID, PHONE, "Mamá", Source.PHONE, false, NOW.minusSeconds(100))));

    BotContact renamed = useCase.update(OWNER, BOT_ID, "+34600111222", null, "  ");

    assertThat(renamed.name()).isNull();
    assertThat(renamed.muted()).isFalse();
    verify(conversations, never()).findByBotIdAndJid(any(), any());
  }

  @Test
  void updateOnAnUnknownRowIs400() {
    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> useCase.update(OWNER, BOT_ID, "+34600111222", true, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void deleteUnmutesThenDeletesAndIsIdempotent() {
    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.of(
        BotContact.create(BOT_ID, PHONE, null, Source.MANUAL, true, NOW)));
    Conversation thread = Conversation.start(ConversationId.of("c-1"), BOT_ID, JID, NOW.minusSeconds(60));
    thread.pauseForContact(NOW.minusSeconds(30));
    when(conversations.findByBotIdAndJid(BOT_ID, JID)).thenReturn(Optional.of(thread));

    useCase.delete(OWNER, BOT_ID, "+34600111222");

    assertThat(thread.isBotPaused()).isFalse();
    verify(contacts).delete(BOT_ID, PHONE);

    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.empty());
    useCase.delete(OWNER, BOT_ID, "+34600111222"); // no throw
  }

  @Test
  void listReturnsRowsAndSwitchState() {
    bot.setCoexistence(true, NOW);
    bot.setPhoneContactsSync(true, NOW);
    bot.markPhoneContactsSynced(NOW);
    when(contacts.findByBotId(BOT_ID)).thenReturn(java.util.List.of());

    BotContactsUseCase.Directory d = useCase.list(OWNER, BOT_ID);

    assertThat(d.contacts()).isEmpty();
    assertThat(d.phoneContactsSync()).isTrue();
    assertThat(d.phoneContactsSyncedAt()).isEqualTo(NOW);
    assertThat(d.coexistence()).isTrue();
  }

  @Test
  void enablingSyncRequestsTheFullPullAndSurvivesMetaRefusing() {
    bot.setCoexistence(true, NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    PhoneSyncResult ok = useCase.setPhoneSync(OWNER, BOT_ID, true);
    assertThat(ok.enabled()).isTrue();
    assertThat(ok.syncRequested()).isTrue();
    assertThat(bot.phoneContactsSync()).isTrue();
    verify(coexistence).requestContactSync("PNID_1");

    doThrow(new CoexistenceSyncException("(#100) Sync already performed", null))
        .when(coexistence).requestContactSync("PNID_1");
    PhoneSyncResult refused = useCase.setPhoneSync(OWNER, BOT_ID, true);
    assertThat(refused.enabled()).isTrue();
    assertThat(refused.syncRequested()).isFalse();
    assertThat(refused.syncRequestError()).contains("Sync already performed");
  }

  @Test
  void enablingSyncOnANonCoexistenceBotIsAConflictAndDisablingNeverCallsMeta() {
    assertThatThrownBy(() -> useCase.setPhoneSync(OWNER, BOT_ID, true))
        .isInstanceOf(IllegalStateException.class);

    bot.setCoexistence(true, NOW);
    bot.setPhoneContactsSync(true, NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));
    PhoneSyncResult off = useCase.setPhoneSync(OWNER, BOT_ID, false);
    assertThat(off.enabled()).isFalse();
    verify(coexistence, never()).requestContactSync(any());
  }

  @Test
  void everyCallRefusesNonOwners() {
    assertThatThrownBy(() -> useCase.list(UserId.of("u-other"), BOT_ID))
        .isInstanceOf(BotOwnershipException.class);
  }
}
