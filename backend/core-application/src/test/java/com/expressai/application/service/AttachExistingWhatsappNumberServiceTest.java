package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.port.in.AttachExistingWhatsappNumberUseCase.Command;
import com.expressai.application.port.in.ProvisionVoicemailUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.application.port.out.WabaLookupException;
import com.expressai.application.port.out.WabaPhoneNumberDirectory;
import com.expressai.application.port.out.WabaPhoneNumberDirectory.WabaPhoneNumber;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotStatus;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.VoiceCallSettings;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AttachExistingWhatsappNumberServiceTest {

  private static final Instant NOW = Instant.parse("2026-10-22T10:00:00Z");
  private static final UserId OWNER = UserId.of("user-1");
  private static final BotId BOT = BotId.of("bot-1");

  @Mock private BotRepository bots;
  @Mock private WabaPhoneNumberDirectory directory;
  @Mock private WabaAppSubscriptionGateway subscription;
  @Mock private Clock clock;
  @Mock private com.expressai.application.port.in.AnnounceChannelUseCase announceChannel;
  @Mock private ProvisionVoicemailUseCase provisionVoicemail;

  private AttachExistingWhatsappNumberService service;

  @BeforeEach
  void setUp() {
    service = new AttachExistingWhatsappNumberService(
        bots, directory, subscription, clock, provisionVoicemail, announceChannel, OwnerFixtures.OFF);
  }

  @Test
  void attachesTheNumberMetaListsAndSubscribesTheApp() {
    Bot bot = draftBot();
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));
    when(bots.findByWhatsappPhoneNumberId("1252791134588536")).thenReturn(Optional.empty());
    when(directory.listPhoneNumbers("1072419082066023")).thenReturn(List.of(
        new WabaPhoneNumber("999", "+34 600 00 00 00", "Other", false),
        new WabaPhoneNumber("1252791134588536", "+34 600 00 00 93", "DemoShop", true)));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    Bot result = service.attach(cmd());

    assertThat(result.status()).isEqualTo(BotStatus.CONNECTED);
    assertThat(result.whatsappPhoneNumberId()).contains("1252791134588536");
    assertThat(result.whatsappBusinessAccountId()).contains("1072419082066023");
    assertThat(result.whatsappNumber()).contains("34600000093");
    assertThat(result.isCoexistence()).isTrue();
    // Already live on Meta's side: never PIN-registered.
    assertThat(result.whatsappRegisterPin()).isEmpty();
    verify(subscription).subscribeApp("1072419082066023");
    verify(provisionVoicemail, never()).submit(any());
    verify(announceChannel).announce(any(), org.mockito.ArgumentMatchers.eq(
        com.expressai.domain.enums.ConversationChannel.WHATSAPP));
  }

  @Test
  void aCloudOnlyNumberIsNotMarkedCoexistence() {
    when(bots.findById(BOT)).thenReturn(Optional.of(draftBot()));
    when(bots.findByWhatsappPhoneNumberId("1252791134588536")).thenReturn(Optional.empty());
    when(directory.listPhoneNumbers("1072419082066023")).thenReturn(List.of(
        new WabaPhoneNumber("1252791134588536", "+34 600 00 00 93", "DemoShop", false)));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    assertThat(service.attach(cmd()).isCoexistence()).isFalse();
  }

  @Test
  void aNumberMetaDoesNotListIsRefusedAndNothingIsSaved() {
    when(bots.findById(BOT)).thenReturn(Optional.of(draftBot()));
    when(bots.findByWhatsappPhoneNumberId("1252791134588536")).thenReturn(Optional.empty());
    when(directory.listPhoneNumbers("1072419082066023")).thenReturn(List.of(
        new WabaPhoneNumber("999", "+34 600 00 00 00", "Other", false)));

    assertThatThrownBy(() -> service.attach(cmd()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("is not on WhatsApp Business Account");
    verifyNoInteractions(subscription);
    verify(bots, never()).save(any());
    org.mockito.Mockito.verifyNoInteractions(announceChannel);
  }

  @Test
  void metasRefusalPropagatesAndNothingIsSaved() {
    when(bots.findById(BOT)).thenReturn(Optional.of(draftBot()));
    when(bots.findByWhatsappPhoneNumberId("1252791134588536")).thenReturn(Optional.empty());
    when(directory.listPhoneNumbers("1072419082066023"))
        .thenThrow(new WabaLookupException("Unsupported get request", null));

    assertThatThrownBy(() -> service.attach(cmd())).isInstanceOf(WabaLookupException.class);
    verifyNoInteractions(subscription);
    verify(bots, never()).save(any());
    org.mockito.Mockito.verifyNoInteractions(announceChannel);
  }

  @Test
  void aNumberOnAnotherBotIsRefusedBeforeAskingMeta() {
    Bot other = Bot.create(BotId.of("bot-2"), OWNER, "Other", "x", NOW);
    other.attachWhatsappPhoneNumber("1252791134588536", null, NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(draftBot()));
    when(bots.findByWhatsappPhoneNumberId("1252791134588536")).thenReturn(Optional.of(other));

    assertThatThrownBy(() -> service.attach(cmd()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("bot-2");
    verifyNoInteractions(directory, subscription);
  }

  @Test
  void aBotThatAlreadyHasADifferentNumberIsRefused() {
    Bot bot = draftBot();
    bot.attachWhatsappPhoneNumber("555", null, NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.attach(cmd()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Disconnect it");
    verifyNoInteractions(directory, subscription);
  }

  @Test
  void theSameNumberOnTheSameBotIsANoOp() {
    Bot bot = draftBot();
    bot.attachWhatsappPhoneNumber("1252791134588536", null, NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));

    assertThat(service.attach(cmd())).isSameAs(bot);
    verifyNoInteractions(directory, subscription);
    verify(bots, never()).save(any());
    org.mockito.Mockito.verifyNoInteractions(announceChannel);
  }

  @Test
  void someoneElsesBotIsRefused() {
    when(bots.findById(BOT)).thenReturn(Optional.of(
        Bot.create(BOT, UserId.of("someone-else"), "Concierge", "Friendly", NOW)));

    assertThatThrownBy(() -> service.attach(cmd())).isInstanceOf(BotOwnershipException.class);
    verifyNoInteractions(directory, subscription);
  }

  @Test
  void aVoiceEnabledBotGetsItsVoicemailSubmitted() {
    Bot bot = draftBot();
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    bot.configureVoiceCalls(new VoiceCallSettings(true, "Ana", null, Set.of(),
        LocalTime.of(9, 0), LocalTime.of(18, 0)), NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));
    when(bots.findByWhatsappPhoneNumberId("1252791134588536")).thenReturn(Optional.empty());
    when(directory.listPhoneNumbers("1072419082066023")).thenReturn(List.of(
        new WabaPhoneNumber("1252791134588536", "+34 600 00 00 93", "DemoShop", true)));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    service.attach(cmd());

    verify(provisionVoicemail).submit(BOT);
  }

  @Test
  void nonNumericIdsAreRefusedByTheCommand() {
    assertThatThrownBy(() -> new Command(OWNER, BOT, "1072419082066023", "+34 600 00 00 93"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("phoneNumberId");
    assertThatThrownBy(() -> new Command(OWNER, BOT, "", "1252791134588536"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("wabaId");
  }

  private static Bot draftBot() {
    return Bot.create(BOT, OWNER, "DemoShop", "Friendly", NOW);
  }

  private static Command cmd() {
    return new Command(OWNER, BOT, " 1072419082066023 ", "1252791134588536");
  }

  @Test
  void refusesManagerNumber() {
    service = new AttachExistingWhatsappNumberService(
        bots, directory, subscription, clock, provisionVoicemail, announceChannel, new ManagerNumber(cmd().phoneNumberId(), "34555", ""));
    when(bots.findById(BOT)).thenReturn(java.util.Optional.of(draftBot()));
    assertThatThrownBy(() -> service.attach(cmd()))
        .isInstanceOf(com.expressai.domain.exception.AssistantConflictException.class);
    verify(bots, never()).save(any());
  }
}
