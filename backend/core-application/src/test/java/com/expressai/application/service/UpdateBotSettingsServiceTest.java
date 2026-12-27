package com.expressai.application.service;

import com.expressai.application.port.out.WabaLookupException;
import com.expressai.application.port.out.WabaPhoneNumberDirectory.WabaPhoneNumber;
import static org.mockito.Mockito.lenient;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.RefreshWebsiteKnowledgeUseCase;
import com.expressai.application.port.in.UpdateBotSettingsUseCase;
import com.expressai.application.port.in.UpdateBotSettingsUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstructionVersionRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstructionVersion;
import com.expressai.domain.entity.InstructionVersion.Source;
import com.expressai.domain.enums.ReplyMode;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BusinessProfile;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UpdateBotSettingsServiceTest {

  private static final Instant NOW = Instant.parse("2026-04-26T12:00:00Z");
  private static final UserId OWNER = UserId.of("owner-1");
  private static final BotId BOT_ID = BotId.of("bot-1");

  @Mock private BotRepository bots;
  @Mock private InstructionVersionRepository versions;
  @Mock private Clock clock;
  @Mock private RefreshWebsiteKnowledgeUseCase websiteKnowledge;
  @Mock private WabaAppSubscriptionGateway wabaSubscription;
  @Mock private com.expressai.application.port.out.WabaPhoneNumberDirectory wabaNumbers;

  private UpdateBotSettingsUseCase service;

  @BeforeEach
  void setUp() {
    service = new UpdateBotSettingsService(
        bots, clock, new ProductFlavorPolicy("EXPRESSAI"), websiteKnowledge, wabaSubscription,
        wabaNumbers, versions, () -> "v1", (id, change) -> change.get());
  }

  private Bot existingBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Old Name", "Old Personality", NOW.minusSeconds(86400));
    bot.changeReplyMode(ReplyMode.ALL, NOW.minusSeconds(86400));
    bot.changeAvatar("https://cdn.example/old.png", NOW.minusSeconds(86400));
    bot.setDailyMessageLimit(10, NOW.minusSeconds(86400));
    bot.setNotificationEmail(Email.of("notif@old.com"), NOW.minusSeconds(86400));
    return bot;
  }

  private void primeBotLookup() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(existingBot()));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
  }

  @Test
  void rejects_whenBotNotFound() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.update(new Command(OWNER, BOT_ID).name("X")))
        .isInstanceOf(BotNotFoundException.class);

    verify(bots, never()).save(any());
  }

  @Test
  void rejects_whenRequesterIsNotOwner() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(existingBot()));

    assertThatThrownBy(() ->
        service.update(new Command(UserId.of("intruder"), BOT_ID).name("X")))
        .isInstanceOf(BotOwnershipException.class);

    verify(bots, never()).save(any());
  }

  @Test
  void updatesNamePersonalityAndReplyMode() {
    primeBotLookup();

    Bot updated = service.update(new Command(OWNER, BOT_ID)
        .name("New Name")
        .personality("New Personality")
        .replyMode(ReplyMode.WHITELIST));

    assertThat(updated.name()).isEqualTo("New Name");
    assertThat(updated.personality()).isEqualTo("New Personality");
    assertThat(updated.replyMode()).isEqualTo(ReplyMode.WHITELIST);
    assertThat(updated.updatedAt()).isEqualTo(NOW);
  }

  @Test
  void clearsAvatarWhenClearAvatarRequested() {
    primeBotLookup();

    Bot updated = service.update(new Command(OWNER, BOT_ID).clearAvatarUrl());

    assertThat(updated.avatarUrl()).isEmpty();
  }

  @Test
  void setsAvatarToNewValue() {
    primeBotLookup();

    Bot updated = service.update(
        new Command(OWNER, BOT_ID).avatarUrl("https://cdn.example/new.png"));

    assertThat(updated.avatarUrl()).contains("https://cdn.example/new.png");
  }

  @Test
  void replacesWhitelistNumbers() {
    primeBotLookup();

    List<E164Phone> phones = List.of(E164Phone.of("+5511999999999"), E164Phone.of("+14155552671"));
    Bot updated = service.update(new Command(OWNER, BOT_ID).whitelistNumbers(phones));

    assertThat(updated.whitelist()).containsExactlyElementsOf(phones);
  }

  @Test
  void replacesEmailAllowlistAndDeduplicates() {
    primeBotLookup();

    Bot updated = service.update(new Command(OWNER, BOT_ID).emailAllowlist(List.of(
        Email.of("a@example.com"),
        Email.of("A@Example.COM"),
        Email.of("b@example.com"))));

    assertThat(updated.emailAllowlist())
        .extracting(Email::value)
        .containsExactly("a@example.com", "b@example.com");
  }

  @Test
  void rejectsEmailAllowlistWithMoreThan50Entries() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(existingBot()));

    List<Email> tooMany = IntStream.rangeClosed(1, 51)
        .mapToObj(i -> Email.of("user" + i + "@example.com"))
        .toList();

    assertThatThrownBy(() ->
        service.update(new Command(OWNER, BOT_ID).emailAllowlist(tooMany)))
        .isInstanceOf(IllegalArgumentException.class);

    verify(bots, never()).save(any());
  }

  @Test
  void setsDailyMessageLimitToPositiveValue() {
    primeBotLookup();

    Bot updated = service.update(new Command(OWNER, BOT_ID).dailyMessageLimit(50));

    assertThat(updated.dailyMessageLimit()).contains(50);
  }

  @Test
  void clearsDailyMessageLimit() {
    primeBotLookup();

    Bot updated = service.update(new Command(OWNER, BOT_ID).clearDailyMessageLimit());

    assertThat(updated.dailyMessageLimit()).isEmpty();
  }

  @Test
  void setsLanguageToEn() {
    primeBotLookup();

    Bot updated = service.update(new Command(OWNER, BOT_ID).language("en"));

    assertThat(updated.language()).isEqualTo("en");
  }

  @Test
  void setsCategory() {
    primeBotLookup();

    Bot updated = service.update(
        new Command(OWNER, BOT_ID).category(com.expressai.domain.enums.BotCategory.HR));

    assertThat(updated.category()).isEqualTo(com.expressai.domain.enums.BotCategory.HR);
  }

  @Test
  void rejectsUnsupportedLanguage() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(existingBot()));

    assertThatThrownBy(() ->
        service.update(new Command(OWNER, BOT_ID).language("fr")))
        .isInstanceOf(IllegalArgumentException.class);

    verify(bots, never()).save(any());
  }

  @Test
  void setsAndClearsNotificationEmail() {
    primeBotLookup();

    Bot updated = service.update(
        new Command(OWNER, BOT_ID).notificationEmail(Email.of("new@example.com")));
    assertThat(updated.notificationEmail()).contains(Email.of("new@example.com"));
  }

  @Test
  void clearsNotificationEmail() {
    primeBotLookup();

    Bot updated = service.update(new Command(OWNER, BOT_ID).clearNotificationEmail());

    assertThat(updated.notificationEmail()).isEmpty();
  }

  @Test
  void setsAndClearsWhatsappBusinessAccountId() {
    primeConnectedBot("PNID_1");

    Bot set = service.update(new Command(OWNER, BOT_ID).whatsappBusinessAccountId("WABA_123"));
    assertThat(set.whatsappBusinessAccountId()).contains("WABA_123");

    primeConnectedBot("PNID_1");
    Bot cleared = service.update(new Command(OWNER, BOT_ID).clearWhatsappBusinessAccountId());
    assertThat(cleared.whatsappBusinessAccountId()).isEmpty();
  }

  @Test
  void settingAWabaIdSubscribesTheAppToIt() {
    primeConnectedBot("PNID_1");

    service.update(new Command(OWNER, BOT_ID).whatsappBusinessAccountId("WABA_123"));

    verify(wabaSubscription).subscribeApp("WABA_123");
  }

  @Test
  void resavingTheSameWabaIdDoesNotCallMeta() {
    Bot bot = existingBot();
    bot.setWhatsappBusinessAccountId("WABA_123", NOW.minusSeconds(86400));
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    service.update(new Command(OWNER, BOT_ID).whatsappBusinessAccountId("WABA_123"));

    verifyNoInteractions(wabaSubscription);
  }

  @Test
  void savesTheWabaIdEvenWhenSubscribingFails() {
    primeConnectedBot("PNID_1");
    doThrow(new RuntimeException("graph 500")).when(wabaSubscription).subscribeApp("WABA_123");

    Bot set = service.update(new Command(OWNER, BOT_ID).whatsappBusinessAccountId("WABA_123"));

    assertThat(set.whatsappBusinessAccountId()).contains("WABA_123");
    verify(bots).save(any(Bot.class));
  }

  @Test
  void clearingTheWabaIdDoesNotCallMeta() {
    primeBotLookup();

    service.update(new Command(OWNER, BOT_ID).clearWhatsappBusinessAccountId());

    verifyNoInteractions(wabaSubscription);
  }

  @Test
  void doesNotTouchUntouchedFields() {
    primeBotLookup();

    Bot updated = service.update(new Command(OWNER, BOT_ID).name("New Name"));

    assertThat(updated.personality()).isEqualTo("Old Personality");
    assertThat(updated.avatarUrl()).contains("https://cdn.example/old.png");
    assertThat(updated.replyMode()).isEqualTo(ReplyMode.ALL);
    assertThat(updated.dailyMessageLimit()).contains(10);
    assertThat(updated.notificationEmail()).contains(Email.of("notif@old.com"));
  }

  @Test
  void updatesTheBusinessTimezone() {
    primeBotLookup();

    Bot updated = service.update(new Command(OWNER, BOT_ID).timezone("America/Sao_Paulo"));

    assertThat(updated.timezone()).isEqualTo("America/Sao_Paulo");
    assertThat(updated.updatedAt()).isEqualTo(NOW);
  }

  @Test
  void rejectsAnUnknownTimezone() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(existingBot()));

    assertThatThrownBy(() -> service.update(new Command(OWNER, BOT_ID).timezone("Mars/Olympus")))
        .isInstanceOf(IllegalArgumentException.class);
    verify(bots, never()).save(any(Bot.class));
  }

  @Test
  void aNewWebsiteSubmitsExactlyOneFetch() {
    primeBotLookup();

    Bot updated = service.update(new Command(OWNER, BOT_ID).businessProfile(
        new BusinessProfile("https://ana.example", "Meal prep", null, "Castelló", null, null, null, null)));

    assertThat(updated.businessProfile().city()).isEqualTo("Castelló");
    assertThat(updated.websiteKnowledge().isPending()).isTrue();
    verify(websiteKnowledge).submit(BOT_ID);
  }

  @Test
  void aProfileEditWithoutAWebsiteChangeSubmitsNothing() {
    Bot existing = existingBot();
    existing.setBusinessProfile(new BusinessProfile("https://ana.example", null, null, null, null,
        null, null, null), NOW.minusSeconds(600));
    existing.completeWebsiteFetch("brief", NOW.minusSeconds(500));
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(existing));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    Bot updated = service.update(new Command(OWNER, BOT_ID).businessProfile(
        new BusinessProfile("https://ana.example", "New description", null, null, null, null, null, null)));

    assertThat(updated.websiteKnowledge().brief()).isEqualTo("brief");
    verify(websiteKnowledge, never()).submit(any());
  }

  @Test
  void historyAndBotAreWrittenInsideTheSameLockedChange() {
    primeBotLookup();
    var inside = new boolean[1];
    var locked = new UpdateBotSettingsService(bots, clock, new ProductFlavorPolicy("EXPRESSAI"),
        websiteKnowledge, wabaSubscription, wabaNumbers, versions, () -> "v1", (id, change) -> {
          org.mockito.Mockito.verifyNoInteractions(bots, versions);
          Bot saved = change.get();
          var order = org.mockito.Mockito.inOrder(versions, bots);
          order.verify(versions).insert(
              new InstructionVersion("v1", BOT_ID, "Old Personality", Source.OWNER, NOW));
          order.verify(versions).trim(BOT_ID, 50);
          order.verify(bots).save(any());
          inside[0] = true;
          return saved;
        });
    assertThat(locked.update(new Command(OWNER, BOT_ID).personality("new")).personality())
        .isEqualTo("new");
    assertThat(inside[0]).isTrue();
  }

  @Test
  void aFailedTrimFailsTheWholeChange() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(existingBot()));
    doThrow(new RuntimeException("private row")).when(versions).trim(BOT_ID, 50);
    assertThatThrownBy(() -> service.update(new Command(OWNER, BOT_ID).personality("new")))
        .isInstanceOf(RuntimeException.class);
    verify(bots, never()).save(any());
  }

  @Test
  void unchangedTextDoesNotWriteHistory() {
    primeBotLookup();
    service.update(new Command(OWNER, BOT_ID).personality("Old Personality"));
    verifyNoInteractions(versions);
  }

  @Test
  void failedHistoryWriteLeavesEvenTheLoadedBotUnchanged() {
    Bot live = existingBot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(live));
    when(clock.now()).thenReturn(NOW);
    doThrow(new RuntimeException("db")).when(versions).insert(any());
    assertThatThrownBy(() -> service.update(new Command(OWNER, BOT_ID).personality("new")))
        .isInstanceOf(RuntimeException.class);
    verify(bots, never()).save(any());
    assertThat(live.personality()).isEqualTo("Old Personality");
  }


  private void primeConnectedBot(String numberOnTheWaba) {
    Bot bot = existingBot();
    bot.attachWhatsappPhoneNumber("PNID_1", null, NOW.minusSeconds(86400));
    lenient().when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    lenient().when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(wabaNumbers.listPhoneNumbers("WABA_123")).thenReturn(List.of(
        new WabaPhoneNumber(numberOnTheWaba, null, null, true)));
  }

  @Test
  void refusesAWabaThatDoesNotHoldTheBotsNumber() {
    primeConnectedBot("SOMEONE_ELSES");
    assertRefused();
  }

  @Test
  void refusesAWabaForABotWithoutANumber() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(existingBot()));
    assertRefused();
    verifyNoInteractions(wabaNumbers);
  }

  @Test
  void aRefusedLookupDoesNotTellWhetherTheAccountExists() {
    primeConnectedBot("PNID_1");
    when(wabaNumbers.listPhoneNumbers("WABA_123"))
        .thenThrow(new WabaLookupException("Object WABA_123 exists elsewhere", null));
    assertRefused();
  }

  @Test
  void refusesAWabaWhenTheNumberChangedWhileMetaAnswered() {
    primeConnectedBot("PNID_1");
    Bot moved = existingBot();
    moved.attachWhatsappPhoneNumber("PNID_2", null, NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connected()), Optional.of(moved));
    assertRefused();
  }

  @Test
  void aStrangerCannotUseTheCheckToProbeAccounts() {
    primeConnectedBot("PNID_1");
    assertThatThrownBy(() -> service.update(
        new Command(UserId.of("stranger"), BOT_ID).whatsappBusinessAccountId("WABA_123")))
        .isInstanceOf(BotOwnershipException.class);
    verifyNoInteractions(wabaNumbers);
  }

  private Bot connected() {
    Bot bot = existingBot();
    bot.attachWhatsappPhoneNumber("PNID_1", null, NOW.minusSeconds(86400));
    return bot;
  }

  private void assertRefused() {
    assertThatThrownBy(() -> service.update(
        new Command(OWNER, BOT_ID).whatsappBusinessAccountId("WABA_123")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Connect this assistant's WhatsApp number first: the account must hold that number.");
    verify(bots, never()).save(any());
    verifyNoInteractions(wabaSubscription);
  }
}
