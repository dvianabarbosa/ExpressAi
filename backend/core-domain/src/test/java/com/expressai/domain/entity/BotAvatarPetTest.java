package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.enums.AssistantPetColor;
import com.expressai.domain.enums.AssistantPetGlasses;
import com.expressai.domain.enums.AssistantPetHair;
import com.expressai.domain.enums.AssistantPetHairColor;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.PetLook;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Pet or photo, never both (spec assistant-appearance). */
class BotAvatarPetTest {

  private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
  private static final Instant LATER = NOW.plusSeconds(60);
  private static final String PET_JPEG = "data:image/jpeg;base64,PET";
  private static final String PHOTO = "data:image/jpeg;base64,PHOTO";
  private static final PetLook DRESSED =
      new PetLook(
          AssistantPetColor.CORAL,
          AssistantPetHair.LONG,
          AssistantPetHairColor.GINGER,
          AssistantPetGlasses.SQUARE);

  private Bot newBot() {
    return Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Luna", "Be kind.", NOW);
  }

  @Test
  void newBotHasNeitherPetNorPhoto() {
    Bot bot = newBot();
    assertThat(bot.avatarPet()).isEmpty();
    assertThat(bot.avatarLook()).isEmpty();
    assertThat(bot.avatarUrl()).isEmpty();
  }

  @Test
  void choosingAPetReplacesAPhoto() {
    Bot bot = newBot();
    bot.changeAvatar(PHOTO, NOW);

    bot.choosePet(PetLook.plain(AssistantPetColor.LILAC), PET_JPEG, LATER);

    assertThat(bot.avatarPet()).contains(AssistantPetColor.LILAC);
    assertThat(bot.avatarUrl()).contains(PET_JPEG);
    assertThat(bot.updatedAt()).isEqualTo(LATER);
  }

  @Test
  void aPhotoClearsThePet() {
    Bot bot = newBot();
    bot.choosePet(PetLook.plain(AssistantPetColor.SKY), PET_JPEG, NOW);

    bot.changeAvatar(PHOTO, LATER);

    assertThat(bot.avatarPet()).isEmpty();
    assertThat(bot.avatarUrl()).contains(PHOTO);
  }

  @Test
  void removingTheAvatarClearsBoth() {
    Bot bot = newBot();
    bot.choosePet(DRESSED, PET_JPEG, NOW);

    bot.changeAvatar("", LATER);

    assertThat(bot.avatarPet()).isEmpty();
    assertThat(bot.avatarLook()).isEmpty();
    assertThat(bot.avatarUrl()).isEmpty();
  }

  @Test
  void importingTheWhatsappPhotoClearsThePet() {
    // SyncBotAvatarService.importFromWhatsapp stores Meta's photo through changeAvatar.
    Bot bot = newBot();
    bot.choosePet(DRESSED, PET_JPEG, NOW);

    bot.changeAvatar("data:image/jpeg;base64,FROM_WHATSAPP", LATER);

    assertThat(bot.avatarPet()).isEmpty();
    assertThat(bot.avatarLook()).isEmpty();
  }

  @Test
  void aPetNeedsItsJpegRender() {
    Bot bot = newBot();
    PetLook green = PetLook.plain(AssistantPetColor.GREEN);
    assertThatThrownBy(() -> bot.choosePet(green, null, NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> bot.choosePet(green, "https://x.test/a.png", NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(bot.avatarPet()).isEmpty();
  }

  @Test
  void aPetWithAccessoriesThenAPhotoThenAPetAgainHasNoAccessories() {
    Bot bot = newBot();
    bot.choosePet(DRESSED, PET_JPEG, NOW);
    assertThat(bot.avatarLook()).contains(DRESSED);

    bot.changeAvatar(PHOTO, LATER);
    bot.choosePet(PetLook.plain(AssistantPetColor.CORAL), PET_JPEG, LATER.plusSeconds(60));

    PetLook look = bot.avatarLook().orElseThrow();
    assertThat(look.color()).isEqualTo(AssistantPetColor.CORAL);
    assertThat(look.hair()).isNull();
    assertThat(look.hairColor()).isNull();
    assertThat(look.glasses()).isNull();
  }

  @Test
  void choosingALookWithoutGlassesDropsEarlierGlasses() {
    Bot bot = newBot();
    bot.choosePet(DRESSED, PET_JPEG, NOW);

    bot.choosePet(
        new PetLook(
            AssistantPetColor.CORAL, AssistantPetHair.LONG, AssistantPetHairColor.GINGER, null),
        PET_JPEG,
        LATER);

    PetLook look = bot.avatarLook().orElseThrow();
    assertThat(look.glasses()).isNull();
    assertThat(look.hair()).isEqualTo(AssistantPetHair.LONG);
  }

  @Test
  void restoringThePetDoesNotTouchUpdatedAt() {
    Bot bot = newBot();
    bot.restoreAvatarPet(PetLook.plain(AssistantPetColor.NIGHT));
    assertThat(bot.avatarPet()).contains(AssistantPetColor.NIGHT);
    assertThat(bot.updatedAt()).isEqualTo(NOW);
  }
}
