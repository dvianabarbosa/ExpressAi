package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.SyncPhoneContactsUseCase;
import com.expressai.application.port.in.SyncPhoneContactsUseCase.Action;
import com.expressai.application.port.in.SyncPhoneContactsUseCase.Command;
import com.expressai.application.port.in.SyncPhoneContactsUseCase.ContactChange;
import com.expressai.application.port.in.SyncPhoneContactsUseCase.Result;
import com.expressai.application.port.out.BotContactRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotContact;
import com.expressai.domain.entity.BotContact.Source;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SyncPhoneContactsServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-09T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final E164Phone PHONE = E164Phone.of("+34600111222");

  @Mock private BotRepository bots;
  @Mock private BotContactRepository contacts;
  @Mock private ConversationRepository conversations;
  @Mock private Clock clock;

  private SyncPhoneContactsUseCase useCase;
  private Bot bot;

  @BeforeEach
  void setUp() {
    useCase = new SyncPhoneContactsService(bots, contacts, conversations, clock, OwnerFixtures.OFF, org.mockito.Mockito.mock(ManagerLinks.class));
    bot = Bot.create(BOT_ID, UserId.of("u-1"), "Bot", "p", NOW.minusSeconds(86400));
    bot.attachWhatsappPhoneNumber("PNID_1", null, NOW.minusSeconds(86400));
    bot.setCoexistence(true, NOW.minusSeconds(86400));
    bot.setPhoneContactsSync(true, NOW.minusSeconds(86400));
    lenient().when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(bot));
  }

  private static ContactChange add(String digits, String full, String first) {
    return new ContactChange(digits, full, first, Action.ADD);
  }

  @Test
  void addOfANewNumberCreatesAMutedPhoneRowAndPausesAnExistingThread() {
    when(clock.now()).thenReturn(NOW);
    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.empty());
    when(contacts.countByBotId(BOT_ID)).thenReturn(10);
    Conversation thread = Conversation.start(ConversationId.of("c-1"), BOT_ID,
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(60));
    when(conversations.findByBotIdAndJid(BOT_ID, thread.jid())).thenReturn(Optional.of(thread));
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Result r = useCase.apply(new Command("PNID_1", List.of(add("34600111222", "Mamá", "Mamá"))));

    assertThat(r.applied()).isEqualTo(1);
    ArgumentCaptor<BotContact> saved = ArgumentCaptor.forClass(BotContact.class);
    verify(contacts).save(saved.capture());
    assertThat(saved.getValue().phone()).isEqualTo(PHONE);
    assertThat(saved.getValue().name()).isEqualTo("Mamá");
    assertThat(saved.getValue().source()).isEqualTo(Source.PHONE);
    assertThat(saved.getValue().muted()).isTrue();
    assertThat(thread.isPausedByContact()).isTrue();
    assertThat(bot.phoneContactsSyncedAt()).contains(NOW);
  }

  @Test
  void addOfAnExistingPhoneRowRefreshesTheNameAndKeepsMuted() {
    when(clock.now()).thenReturn(NOW);
    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.of(
        BotContact.create(BOT_ID, PHONE, "Mama", Source.PHONE, false, NOW.minusSeconds(999))));
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    useCase.apply(new Command("PNID_1", List.of(add("34600111222", "Mamá", null))));

    ArgumentCaptor<BotContact> saved = ArgumentCaptor.forClass(BotContact.class);
    verify(contacts).save(saved.capture());
    assertThat(saved.getValue().name()).isEqualTo("Mamá");
    assertThat(saved.getValue().muted()).isFalse();
    verify(conversations, never()).findByBotIdAndJid(any(), any());
  }

  @Test
  void addMatchingAManualRowIsLeftAlone() {
    when(clock.now()).thenReturn(NOW);
    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.of(
        BotContact.create(BOT_ID, PHONE, "Proveedor", Source.MANUAL, true, NOW.minusSeconds(999))));
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Result r = useCase.apply(new Command("PNID_1", List.of(add("34600111222", "Pepe", "Pepe"))));

    assertThat(r.skipped()).isEqualTo(1);
    verify(contacts, never()).save(any());
  }

  @Test
  void removeDeletesOnlyPhoneRowsAndResumesAContactPausedThread() {
    when(clock.now()).thenReturn(NOW);
    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.of(
        BotContact.create(BOT_ID, PHONE, "Mamá", Source.PHONE, true, NOW.minusSeconds(999))));
    Conversation thread = Conversation.start(ConversationId.of("c-1"), BOT_ID,
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(60));
    thread.pauseForContact(NOW.minusSeconds(30));
    when(conversations.findByBotIdAndJid(BOT_ID, thread.jid())).thenReturn(Optional.of(thread));
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    useCase.apply(new Command("PNID_1",
        List.of(new ContactChange("34600111222", null, null, Action.REMOVE))));

    verify(contacts).delete(BOT_ID, PHONE);
    assertThat(thread.isBotPaused()).isFalse();

    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.of(
        BotContact.create(BOT_ID, PHONE, "Proveedor", Source.MANUAL, true, NOW.minusSeconds(999))));
    useCase.apply(new Command("PNID_1",
        List.of(new ContactChange("34600111222", null, null, Action.REMOVE))));
    verify(contacts).delete(any(), any()); // still exactly one delete: the MANUAL row survived
  }

  @Test
  void syncOffDropsEverything() {
    bot.setPhoneContactsSync(false, NOW);

    Result r = useCase.apply(new Command("PNID_1", List.of(add("34600111222", "Mamá", null))));

    assertThat(r.applied()).isZero();
    assertThat(r.skipped()).isEqualTo(1);
    verify(contacts, never()).save(any());
  }

  @Test
  void unparsableNumberIsSkippedAndTheBatchContinues() {
    when(clock.now()).thenReturn(NOW);
    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.empty());
    when(contacts.countByBotId(BOT_ID)).thenReturn(0);
    lenient().when(conversations.findByBotIdAndJid(any(), any())).thenReturn(Optional.empty());
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Result r = useCase.apply(new Command("PNID_1", List.of(
        add("not-a-number", "X", null), add("34600111222", "Mamá", null))));

    assertThat(r.applied()).isEqualTo(1);
    assertThat(r.skipped()).isEqualTo(1);
  }

  @Test
  void ownNumberIsNeverImported() {
    bot.ensureWhatsappNumber("+34600111222", NOW);
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Result r = useCase.apply(new Command("PNID_1", List.of(add("34600111222", "Yo", null))));

    assertThat(r.skipped()).isEqualTo(1);
    verify(contacts, never()).save(any());
  }

  @Test
  void adminNumberIsNeverImported() {
    bot.linkAdminPhone("34600111222", NOW);
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Result r = useCase.apply(new Command("PNID_1", List.of(add("34600111222", "Yo", null))));

    assertThat(r.skipped()).isEqualTo(1);
    verify(contacts, never()).save(any());
  }

  @Test
  void capIsEnforcedOnNewRows() {
    when(clock.now()).thenReturn(NOW);
    when(contacts.find(BOT_ID, PHONE)).thenReturn(Optional.empty());
    when(contacts.countByBotId(BOT_ID)).thenReturn(BotContact.MAX_PER_BOT);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Result r = useCase.apply(new Command("PNID_1", List.of(add("34600111222", "Mamá", null))));

    assertThat(r.skipped()).isEqualTo(1);
    verify(contacts, never()).save(any());
  }

  @Test
  void unknownPhoneNumberIdIsANoOp() {
    when(bots.findByWhatsappPhoneNumberId("PNID_X")).thenReturn(Optional.empty());
    Result r = useCase.apply(new Command("PNID_X", List.of(add("34600111222", "Mamá", null))));
    assertThat(r.applied()).isZero();
  }

  @Test void sharedPhoneSkipsNormalizedManagerContactOnly() {
    var links = org.mockito.Mockito.mock(ManagerLinks.class);
    when(links.byPhone("34600111222")).thenReturn(Optional.of(
        new ManagerLinks.Link(UserId.of("elsewhere"), "34600111222", NOW, NOW, null)));
    when(clock.now()).thenReturn(NOW);
    useCase = new SyncPhoneContactsService(bots, contacts, conversations, clock,
        new ManagerNumber("PNID_1", "34999", "", BOT_ID.value()), links);
    Result result = useCase.apply(new Command("PNID_1", List.of(
        add("+34 600 111 222", "private", null), add("34600111223", "visitor", null))));
    assertThat(result.applied()).isOne();
    assertThat(result.skipped()).isOne();
    verify(contacts, never()).find(BOT_ID, PHONE);
  }
}
