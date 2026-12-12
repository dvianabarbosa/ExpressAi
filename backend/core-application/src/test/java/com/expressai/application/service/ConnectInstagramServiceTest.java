package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ConnectInstagramUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.InstagramOAuthClient;
import com.expressai.application.port.out.InstagramOAuthClient.LongLivedToken;
import com.expressai.application.port.out.InstagramOAuthClient.Profile;
import com.expressai.application.port.out.InstagramOAuthClient.ShortLivedToken;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ConnectInstagramServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-09T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final String REDIRECT = "https://app.expressai.bot/api/instagram/callback";

  @Mock private BotRepository bots;
  @Mock private InstagramOAuthClient oauth;
  @Mock private InstagramGateway instagram;
  @Mock private Clock clock;
  @Mock private com.expressai.application.port.in.AnnounceChannelUseCase announceChannel;

  private ConnectInstagramService service;

  @BeforeEach
  void setUp() {
    service = new ConnectInstagramService(bots, oauth, instagram, clock, announceChannel);
  }

  private Bot capableBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "p", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM), NOW);
    return bot;
  }

  @Test
  void connectExchangesCodeSubscribesAndBindsAccount() {
    Bot bot = capableBot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(oauth.exchangeCode("the-code", REDIRECT))
        .thenReturn(new ShortLivedToken("short-token", "17841400000000000", null));
    when(oauth.exchangeForLongLived("short-token"))
        .thenReturn(new LongLivedToken("long-token", 5_184_000));
    when(oauth.fetchMe("long-token"))
        .thenReturn(new Profile("17841400000000000", "casaejemplo"));
    when(bots.findByInstagramUserId("17841400000000000")).thenReturn(Optional.empty());
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Bot connected = service.connect(
        new ConnectInstagramUseCase.Command(OWNER, BOT_ID, "the-code", REDIRECT));

    assertThat(connected.isInstagramConnected()).isTrue();
    assertThat(connected.instagramUserId()).contains("17841400000000000");
    assertThat(connected.instagramUsername()).contains("casaejemplo");
    assertThat(connected.instagramAccessToken()).contains("long-token");
    assertThat(connected.instagramTokenExpiresAt()).contains(NOW.plusSeconds(5_184_000));
    verify(instagram).subscribeApp("long-token");
    verify(bots).save(bot);
    verify(announceChannel).announce(any(), org.mockito.ArgumentMatchers.eq(
        com.expressai.domain.enums.ConversationChannel.INSTAGRAM));
  }

  @Test
  void connectKeepsIssuedTokenWhenMetaRefusesTheExchange() {
    // Business Login can hand back an already-long-lived token; ig_exchange_token then fails
    // with "Unsupported request" — the connect must succeed with the issued token.
    Bot bot = capableBot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(oauth.exchangeCode("the-code", REDIRECT))
        .thenReturn(new ShortLivedToken("issued-token", "IG_ID", null));
    when(oauth.exchangeForLongLived("issued-token"))
        .thenThrow(new InstagramOAuthClient.TokenNotExchangeableException("unsupported"));
    when(oauth.fetchMe("issued-token")).thenReturn(new Profile("IG_ID", "casaejemplo"));
    when(bots.findByInstagramUserId("IG_ID")).thenReturn(Optional.empty());
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Bot connected = service.connect(
        new ConnectInstagramUseCase.Command(OWNER, BOT_ID, "the-code", REDIRECT));

    assertThat(connected.instagramAccessToken()).contains("issued-token");
    assertThat(connected.instagramTokenExpiresAt())
        .contains(NOW.plusSeconds(ConnectInstagramService.DEFAULT_LONG_LIVED_SECONDS));
    verify(instagram).subscribeApp("issued-token");
  }

  @Test
  void connectSkipsExchangeWhenIssuedTokenIsAlreadyLongLived() {
    Bot bot = capableBot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(oauth.exchangeCode("the-code", REDIRECT))
        .thenReturn(new ShortLivedToken("issued-token", "IG_ID", 5_184_000L));
    when(oauth.fetchMe("issued-token")).thenReturn(new Profile("IG_ID", "casaejemplo"));
    when(bots.findByInstagramUserId("IG_ID")).thenReturn(Optional.empty());
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Bot connected = service.connect(
        new ConnectInstagramUseCase.Command(OWNER, BOT_ID, "the-code", REDIRECT));

    assertThat(connected.instagramTokenExpiresAt()).contains(NOW.plusSeconds(5_184_000L));
    verify(oauth, never()).exchangeForLongLived(any());
  }

  @Test
  void connectRejectsAccountAlreadyBoundToAnotherBot() {
    Bot bot = capableBot();
    Bot other = Bot.create(BotId.of("b-2"), OWNER, "Other", "p", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(oauth.exchangeCode(any(), any()))
        .thenReturn(new ShortLivedToken("short-token", "IG_ID", null));
    when(oauth.exchangeForLongLived("short-token"))
        .thenReturn(new LongLivedToken("long-token", 5_184_000));
    when(oauth.fetchMe("long-token")).thenReturn(new Profile("IG_ID", "someone"));
    when(bots.findByInstagramUserId("IG_ID")).thenReturn(Optional.of(other));

    assertThatThrownBy(() -> service.connect(
            new ConnectInstagramUseCase.Command(OWNER, BOT_ID, "the-code", REDIRECT)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("already connected");
    verify(instagram, never()).subscribeApp(any());
    verify(bots, never()).save(any());
    org.mockito.Mockito.verifyNoInteractions(announceChannel);
  }

  @Test
  void connectRequiresInstagramCapability() {
    // Bots are born with INSTAGRAM; the gate still applies to one that had it revoked.
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "p", NOW);
    bot.setCapabilities(List.of(), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.connect(
            new ConnectInstagramUseCase.Command(OWNER, BOT_ID, "the-code", REDIRECT)))
        .isInstanceOf(CapabilityNotProvisionedException.class);
  }

  @Test
  void connectRequiresOwnership() {
    Bot bot = capableBot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.connect(
            new ConnectInstagramUseCase.Command(UserId.of("intruder"), BOT_ID, "c", REDIRECT)))
        .isInstanceOf(BotOwnershipException.class);
    org.mockito.Mockito.verifyNoInteractions(announceChannel);
  }

  @Test
  void assertCanConnectChecksTheSameGuards() {
    Bot bot = capableBot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    service.assertCanConnect(OWNER, BOT_ID); // no throw

    assertThatThrownBy(() -> service.assertCanConnect(UserId.of("intruder"), BOT_ID))
        .isInstanceOf(BotOwnershipException.class);
  }
}
