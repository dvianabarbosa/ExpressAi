package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.SyncBotAvatarUseCase;
import com.expressai.application.port.in.SyncBotAvatarUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WhatsappBusinessProfileGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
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
class SyncBotAvatarServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-16T12:00:00Z");
  private static final UserId OWNER = UserId.of("owner-1");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final String PHONE_NUMBER_ID = "111222333";
  private static final String IMPORTED_DATA_URL = "data:image/jpeg;base64,aW1wb3J0ZWQ=";

  @Mock private BotRepository bots;
  @Mock private WhatsappBusinessProfileGateway businessProfile;
  @Mock private Clock clock;

  private SyncBotAvatarUseCase service;

  @BeforeEach
  void setUp() {
    service = new SyncBotAvatarService(bots, businessProfile, clock);
  }

  private Bot connectedBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "Friendly", NOW.minusSeconds(86400));
    bot.attachWhatsappPhoneNumber(PHONE_NUMBER_ID, "+34600111222", NOW.minusSeconds(86400));
    return bot;
  }

  @Test
  void importReplacesAvatarWithWhatsappPhoto() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(businessProfile.fetchProfilePictureDataUrl(PHONE_NUMBER_ID))
        .thenReturn(Optional.of(IMPORTED_DATA_URL));

    Bot updated = service.importFromWhatsapp(new Command(OWNER, BOT_ID));

    assertThat(updated.avatarUrl()).contains(IMPORTED_DATA_URL);
    verify(bots).save(updated);
  }

  @Test
  void importRejectsWhenNumberHasNoPhoto() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    when(businessProfile.fetchProfilePictureDataUrl(PHONE_NUMBER_ID))
        .thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.importFromWhatsapp(new Command(OWNER, BOT_ID)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("no profile photo");
    verify(bots, never()).save(any());
  }

  @Test
  void importRejectsWhenBotNotConnected() {
    Bot draft = Bot.create(BOT_ID, OWNER, "Ana", "Friendly", NOW.minusSeconds(86400));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(draft));

    assertThatThrownBy(() -> service.importFromWhatsapp(new Command(OWNER, BOT_ID)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("no connected WhatsApp number");
  }

  @Test
  void importRejectsWhenBotNotFound() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.importFromWhatsapp(new Command(OWNER, BOT_ID)))
        .isInstanceOf(BotNotFoundException.class);
  }

  @Test
  void importRejectsForeignBot() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));

    assertThatThrownBy(
            () -> service.importFromWhatsapp(new Command(UserId.of("intruder"), BOT_ID)))
        .isInstanceOf(BotOwnershipException.class);
  }

  @Test
  void pushSendsSavedAvatarToWhatsapp() {
    Bot bot = connectedBot();
    bot.changeAvatar("https://cdn.example/avatar.png", NOW.minusSeconds(3600));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    service.pushToWhatsapp(new Command(OWNER, BOT_ID));

    verify(businessProfile)
        .setProfilePicture(PHONE_NUMBER_ID, "https://cdn.example/avatar.png");
  }

  @Test
  void pushRejectsWhenBotHasNoAvatar() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));

    assertThatThrownBy(() -> service.pushToWhatsapp(new Command(OWNER, BOT_ID)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("no saved avatar");
    verify(businessProfile, never()).setProfilePicture(any(), any());
  }

  @Test
  void pushRejectsCoexistenceNumbers() {
    Bot bot = connectedBot();
    bot.setCoexistence(true, NOW.minusSeconds(86400));
    bot.changeAvatar("https://cdn.example/avatar.png", NOW.minusSeconds(3600));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.pushToWhatsapp(new Command(OWNER, BOT_ID)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("WhatsApp Business app");
    verify(businessProfile, never()).setProfilePicture(any(), any());
  }

  @Test
  void pushRejectsWhenBotNotConnected() {
    Bot draft = Bot.create(BOT_ID, OWNER, "Ana", "Friendly", NOW.minusSeconds(86400));
    draft.changeAvatar("https://cdn.example/avatar.png", NOW.minusSeconds(3600));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(draft));

    assertThatThrownBy(() -> service.pushToWhatsapp(new Command(OWNER, BOT_ID)))
        .isInstanceOf(IllegalStateException.class);
    verify(businessProfile, never()).setProfilePicture(any(), any());
  }
}
