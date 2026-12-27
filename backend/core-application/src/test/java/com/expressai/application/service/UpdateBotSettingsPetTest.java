package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
import com.expressai.domain.enums.AssistantPetColor;
import com.expressai.domain.enums.AssistantPetGlasses;
import com.expressai.domain.enums.AssistantPetHair;
import com.expressai.domain.enums.AssistantPetHairColor;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.PetLook;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Pet or photo through the settings update (spec assistant-appearance). */
@ExtendWith(MockitoExtension.class)
class UpdateBotSettingsPetTest {

  private static final Instant NOW = Instant.parse("2026-12-07T12:00:00Z");
  private static final UserId OWNER = UserId.of("owner-1");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final String PET_JPEG = "data:image/jpeg;base64,PET";

  @Mock private BotRepository bots;
  @Mock private InstructionVersionRepository versions;
  @Mock private Clock clock;
  @Mock private RefreshWebsiteKnowledgeUseCase websiteKnowledge;
  @Mock private WabaAppSubscriptionGateway wabaSubscription;

  private UpdateBotSettingsUseCase service;
  private Bot bot;

  @BeforeEach
  void setUp() {
    service = new UpdateBotSettingsService(
        bots, clock, new ProductFlavorPolicy("EXPRESSAI"), websiteKnowledge, wabaSubscription,
        org.mockito.Mockito.mock(com.expressai.application.port.out.WabaPhoneNumberDirectory.class), versions, () -> "v1", (id, change) -> change.get());
    bot = Bot.create(BOT_ID, OWNER, "Luna", "Be kind.", NOW.minusSeconds(3600));
    bot.changeAvatar("https://cdn.example/old.png", NOW.minusSeconds(3600));
    lenient().when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    lenient().when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
  }

  @Test
  void aPetWithItsRenderReplacesThePhoto() {
    Bot saved = service.update(
        new Command(OWNER, BOT_ID)
            .avatarPet(PetLook.plain(AssistantPetColor.CORAL))
            .avatarUrl(PET_JPEG));

    assertThat(saved.avatarPet()).contains(AssistantPetColor.CORAL);
    assertThat(saved.avatarUrl()).contains(PET_JPEG);
  }

  @Test
  void aLookWithAccessoriesIsSaved() {
    PetLook look = new PetLook(
        AssistantPetColor.SKY, AssistantPetHair.LONG, AssistantPetHairColor.BLOND,
        AssistantPetGlasses.ROUND);

    Bot saved = service.update(new Command(OWNER, BOT_ID).avatarPet(look).avatarUrl(PET_JPEG));

    assertThat(saved.avatarLook()).contains(look);
  }

  @Test
  void aLaterLookWithoutAccessoriesReplacesThem() {
    bot.choosePet(
        new PetLook(
            AssistantPetColor.SKY, AssistantPetHair.BUN, AssistantPetHairColor.BLACK,
            AssistantPetGlasses.SQUARE),
        PET_JPEG, NOW.minusSeconds(60));

    Bot saved = service.update(
        new Command(OWNER, BOT_ID)
            .avatarPet(PetLook.plain(AssistantPetColor.SKY))
            .avatarUrl(PET_JPEG));

    assertThat(saved.avatarLook()).contains(PetLook.plain(AssistantPetColor.SKY));
  }

  @Test
  void aPetWithoutItsRenderIsRefusedAndNothingIsSaved() {
    assertThatThrownBy(() -> service.update(
            new Command(OWNER, BOT_ID).avatarPet(PetLook.plain(AssistantPetColor.CORAL))))
        .isInstanceOf(IllegalArgumentException.class);
    verify(bots, never()).save(any());
  }

  @Test
  void aPhotoAloneClearsAPreviousPet() {
    bot.choosePet(PetLook.plain(AssistantPetColor.SKY), PET_JPEG, NOW.minusSeconds(60));

    Bot saved = service.update(
        new Command(OWNER, BOT_ID).avatarUrl("https://cdn.example/new.png"));

    assertThat(saved.avatarPet()).isEmpty();
    assertThat(saved.avatarUrl()).contains("https://cdn.example/new.png");
  }

  @Test
  void removingTheAvatarClearsThePet() {
    bot.choosePet(PetLook.plain(AssistantPetColor.SKY), PET_JPEG, NOW.minusSeconds(60));

    Bot saved = service.update(new Command(OWNER, BOT_ID).clearAvatarUrl());

    assertThat(saved.avatarPet()).isEmpty();
    assertThat(saved.avatarUrl()).isEmpty();
  }

  @Test
  void anUnrelatedUpdateKeepsThePet() {
    bot.choosePet(PetLook.plain(AssistantPetColor.SKY), PET_JPEG, NOW.minusSeconds(60));

    Bot saved = service.update(new Command(OWNER, BOT_ID).name("Luna 2"));

    assertThat(saved.avatarPet()).contains(AssistantPetColor.SKY);
  }
}
