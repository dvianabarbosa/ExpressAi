package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.port.in.OnboardCoexistenceNumberUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.MetaEmbeddedSignupClient;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotStatus;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OnboardCoexistenceNumberServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-25T10:00:00Z");
  private static final UserId OWNER = UserId.of("user-1");
  private static final BotId BOT = BotId.of("bot-1");

  @Mock private BotRepository bots;
  @Mock private MetaEmbeddedSignupClient embeddedSignup;
  @Mock private WabaAppSubscriptionGateway subscription;
  @Mock private Clock clock;
  @Mock private com.expressai.application.port.in.AnnounceChannelUseCase announceChannel;
  @Mock private com.expressai.application.port.in.ProvisionVoicemailUseCase provisionVoicemail;

  private OnboardCoexistenceNumberService service;

  @BeforeEach
  void setUp() {
    service = new OnboardCoexistenceNumberService(
        bots, embeddedSignup, subscription, clock, provisionVoicemail, announceChannel, OwnerFixtures.OFF);
  }

  // ── Voicemail follows the number (2026-09-05) ────────────────────────────

  @Test
  void attachingTheNumberToAVoiceEnabledBotSubmitsVoicemailProvisioning() {
    Bot bot = draftBot();
    bot.setCapabilities(java.util.List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    bot.configureVoiceCalls(new com.expressai.domain.valuetype.VoiceCallSettings(
        true, "Ana", null, java.util.Set.of(), java.time.LocalTime.of(9, 0),
        java.time.LocalTime.of(18, 0)), NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.empty());
    when(clock.now()).thenReturn(NOW);
    when(embeddedSignup.exchangeCodeForToken("the-code")).thenReturn("biz-token");
    when(embeddedSignup.grants("biz-token", "WABA_1", "PNID_1")).thenReturn(true);
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    Bot result = service.onboard(cmd());

    assertThat(result.voicemail().isPending()).isTrue();
    assertThat(result.voicemail().phoneNumberId()).isEqualTo("PNID_1");
    verify(provisionVoicemail).submit(BOT);
  }

  @Test
  void attachingTheNumberToABotWithoutVoiceSubmitsNothing() {
    Bot bot = draftBot();
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.empty());
    when(clock.now()).thenReturn(NOW);
    when(embeddedSignup.exchangeCodeForToken("the-code")).thenReturn("biz-token");
    when(embeddedSignup.grants("biz-token", "WABA_1", "PNID_1")).thenReturn(true);
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    service.onboard(cmd());

    verify(provisionVoicemail, never()).submit(any());
  }

  private static Bot draftBot() {
    return Bot.create(BOT, OWNER, "Concierge", "Friendly", NOW);
  }

  private static Command cmd() {
    return new Command(OWNER, BOT, "the-code", "WABA_1", "PNID_1");
  }

  @Test
  void attachesNumberInCoexistenceModeAndConnects() {
    Bot bot = draftBot();
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.empty());
    when(clock.now()).thenReturn(NOW);
    when(embeddedSignup.exchangeCodeForToken("the-code")).thenReturn("biz-token");
    when(embeddedSignup.grants("biz-token", "WABA_1", "PNID_1")).thenReturn(true);
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    Bot result = service.onboard(cmd());

    assertThat(result.isCoexistence()).isTrue();
    assertThat(result.status()).isEqualTo(BotStatus.CONNECTED);
    assertThat(result.whatsappPhoneNumberId()).contains("PNID_1");
    assertThat(result.whatsappBusinessAccountId()).contains("WABA_1");
    // Coexistence must never register a 2FA PIN — that would fight the phone app.
    assertThat(result.whatsappRegisterPin()).isEmpty();

    verify(embeddedSignup).exchangeCodeForToken("the-code");
    verify(subscription).subscribeApp("WABA_1");
    verify(bots).save(any(Bot.class));
    verify(announceChannel).announce(any(), org.mockito.ArgumentMatchers.eq(
        com.expressai.domain.enums.ConversationChannel.WHATSAPP));
  }

  @Test
  void isIdempotentForSameNumberAlreadyOnboarded() {
    Bot bot = draftBot();
    bot.attachWhatsappPhoneNumber("PNID_1", null, NOW);
    bot.setCoexistence(true, NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));

    Bot result = service.onboard(cmd());

    assertThat(result).isSameAs(bot);
    // The single-use code must not be re-exchanged, and nothing is re-subscribed or re-saved.
    verifyNoInteractions(embeddedSignup, subscription);
    verify(bots, never()).save(any(Bot.class));
    org.mockito.Mockito.verifyNoInteractions(announceChannel);
  }

  @Test
  void rejectsNumberAlreadyBoundToAnotherBot() {
    Bot bot = draftBot();
    Bot other = Bot.create(BotId.of("bot-2"), OWNER, "Other", "x", NOW);
    other.attachWhatsappPhoneNumber("PNID_1", null, NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(other));

    assertThatThrownBy(() -> service.onboard(cmd())).isInstanceOf(IllegalStateException.class);

    verifyNoInteractions(embeddedSignup, subscription);
    verify(bots, never()).save(any(Bot.class));
    org.mockito.Mockito.verifyNoInteractions(announceChannel);
  }

  @Test
  void rejectsBotOwnedByAnotherUser() {
    Bot bot = Bot.create(BOT, UserId.of("someone-else"), "Concierge", "Friendly", NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.onboard(cmd())).isInstanceOf(BotOwnershipException.class);

    verifyNoInteractions(embeddedSignup, subscription);
    org.mockito.Mockito.verifyNoInteractions(announceChannel);
  }

  @Test
  void refusesManagerNumber() {
    service = new OnboardCoexistenceNumberService(
        bots, embeddedSignup, subscription, clock, provisionVoicemail, announceChannel, new ManagerNumber(cmd().phoneNumberId(), "34555", ""));
    when(bots.findById(BOT)).thenReturn(java.util.Optional.of(draftBot()));
    assertThatThrownBy(() -> service.onboard(cmd()))
        .isInstanceOf(com.expressai.domain.exception.AssistantConflictException.class);
    verify(bots, never()).save(any());
  }

  @Test
  void refusesAnAccountOrNumberTheSignUpDidNotShare() {
    when(bots.findById(BOT)).thenReturn(Optional.of(draftBot()));
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.empty());
    when(embeddedSignup.exchangeCodeForToken("the-code")).thenReturn("biz-token");
    when(embeddedSignup.grants("biz-token", "WABA_1", "PNID_1")).thenReturn(false);

    assertThatThrownBy(() -> service.onboard(cmd())).isInstanceOf(IllegalArgumentException.class);

    verifyNoInteractions(subscription, announceChannel);
    verify(bots, never()).save(any(Bot.class));
  }
}
