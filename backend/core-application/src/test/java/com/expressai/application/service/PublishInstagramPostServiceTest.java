package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.PublishInstagramPostUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstagramGateway;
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
class PublishInstagramPostServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-25T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final UserId STRANGER = UserId.of("u-2");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final String IMAGE = "https://cdn.expressai.bot/menu.jpg";

  @Mock private BotRepository bots;
  @Mock private InstagramGateway instagram;

  private PublishInstagramPostService service;

  @BeforeEach
  void setUp() {
    service = new PublishInstagramPostService(bots, instagram);
  }

  private Bot capableBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "p", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM), NOW);
    return bot;
  }

  private Bot connectedBot() {
    Bot bot = capableBot();
    bot.connectInstagram("17841400000000000", "casaejemplo", "ig-token", NOW.plusSeconds(60), NOW);
    return bot;
  }

  @Test
  void publishSendsTheBotsTokenAndReturnsTheMediaId() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    when(instagram.publishImage("ig-token", IMAGE, "Menú de hoy")).thenReturn("MEDIA_9");

    String mediaId = service.publish(new Command(OWNER, BOT_ID, IMAGE, "Menú de hoy"));

    assertThat(mediaId).isEqualTo("MEDIA_9");
  }

  @Test
  void publishOfASingleUrlCallsPublishImageNotPublishCarousel() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    when(instagram.publishImage("ig-token", IMAGE, "Menú de hoy")).thenReturn("MEDIA_9");

    String mediaId = service.publish(
        new Command(OWNER, BOT_ID, List.of(IMAGE), "Menú de hoy"));

    assertThat(mediaId).isEqualTo("MEDIA_9");
    verify(instagram).publishImage("ig-token", IMAGE, "Menú de hoy");
    verify(instagram, never()).publishCarousel(anyString(), any(), any());
  }

  @Test
  void publishOfMultipleUrlsCallsPublishCarouselWithAllOfThemInOrderNotPublishImage() {
    List<String> images = List.of(
        "https://cdn.expressai.bot/1.jpg",
        "https://cdn.expressai.bot/2.jpg",
        "https://cdn.expressai.bot/3.jpg");
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    when(instagram.publishCarousel("ig-token", images, "Menú de la semana"))
        .thenReturn("MEDIA_CAROUSEL_1");

    String mediaId = service.publish(new Command(OWNER, BOT_ID, images, "Menú de la semana"));

    assertThat(mediaId).isEqualTo("MEDIA_CAROUSEL_1");
    verify(instagram).publishCarousel("ig-token", images, "Menú de la semana");
    verify(instagram, never()).publishImage(anyString(), anyString(), any());
  }

  @Test
  void publishRejectsANonOwner() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));

    assertThatThrownBy(() -> service.publish(new Command(STRANGER, BOT_ID, IMAGE, "hola")))
        .isInstanceOf(BotOwnershipException.class);

    verify(instagram, never()).publishImage(anyString(), anyString(), any());
  }

  @Test
  void publishRejectsABotWithoutTheInstagramCapability() {
    // Bots are born with INSTAGRAM; the gate still applies to one that had it revoked.
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "p", NOW);
    bot.setCapabilities(List.of(), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.publish(new Command(OWNER, BOT_ID, IMAGE, "hola")))
        .isInstanceOf(CapabilityNotProvisionedException.class);

    verify(instagram, never()).publishImage(anyString(), anyString(), any());
  }

  @Test
  void publishRejectsABotWithNoInstagramAccountConnected() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(capableBot()));

    assertThatThrownBy(() -> service.publish(new Command(OWNER, BOT_ID, IMAGE, "hola")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("no instagram account connected");

    verify(instagram, never()).publishImage(anyString(), anyString(), any());
  }
}
