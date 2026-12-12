package com.expressai.persistence.bot;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.AssistantPetColor;
import com.expressai.domain.enums.AssistantPetGlasses;
import com.expressai.domain.enums.AssistantPetHair;
import com.expressai.domain.enums.AssistantPetHairColor;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.PetLook;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

/** V126 bots.avatar_mascot and V131 hair/glasses round trip (spec assistant-appearance). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({BotRepositoryAdapter.class, UserRepositoryAdapter.class})
class BotAvatarPetIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-12-07T08:00:00Z").truncatedTo(ChronoUnit.MICROS);
  private static final String PET_JPEG = "data:image/jpeg;base64,PET";

  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  @Test
  void aBotWithoutAPetLoadsWithoutOne() {
    BotId id = seed();
    Bot bot = bots.findById(id).orElseThrow();
    assertThat(bot.avatarPet()).isEmpty();
    assertThat(bot.avatarUrl()).isEmpty();
  }

  @Test
  void thePetAndItsRenderRoundTrip() {
    BotId id = seed();
    Bot bot = bots.findById(id).orElseThrow();
    bot.choosePet(PetLook.plain(AssistantPetColor.CORAL), PET_JPEG, T0.plusSeconds(1));
    bots.save(bot);

    Bot reloaded = bots.findById(id).orElseThrow();
    assertThat(reloaded.avatarPet()).contains(AssistantPetColor.CORAL);
    assertThat(reloaded.avatarLook()).contains(PetLook.plain(AssistantPetColor.CORAL));
    assertThat(reloaded.avatarUrl()).contains(PET_JPEG);
  }

  @Test
  void aPetWithHairAndGlassesRoundTrips() {
    BotId id = seed();
    PetLook look =
        new PetLook(
            AssistantPetColor.SKY,
            AssistantPetHair.LONG,
            AssistantPetHairColor.BLOND,
            AssistantPetGlasses.ROUND);
    Bot bot = bots.findById(id).orElseThrow();
    bot.choosePet(look, PET_JPEG, T0.plusSeconds(1));
    bots.save(bot);

    Bot reloaded = bots.findById(id).orElseThrow();
    assertThat(reloaded.avatarLook()).contains(look);
  }

  @Test
  void aLaterLookWithoutAccessoriesReplacesThem() {
    BotId id = seed();
    Bot bot = bots.findById(id).orElseThrow();
    bot.choosePet(
        new PetLook(
            AssistantPetColor.SKY,
            AssistantPetHair.BUN,
            AssistantPetHairColor.BLACK,
            AssistantPetGlasses.SQUARE),
        PET_JPEG,
        T0.plusSeconds(1));
    bots.save(bot);

    Bot again = bots.findById(id).orElseThrow();
    again.choosePet(PetLook.plain(AssistantPetColor.SKY), PET_JPEG, T0.plusSeconds(2));
    bots.save(again);

    assertThat(bots.findById(id).orElseThrow().avatarLook())
        .contains(PetLook.plain(AssistantPetColor.SKY));
  }

  @Test
  void aPhotoClearsThePersistedPet() {
    BotId id = seed();
    Bot bot = bots.findById(id).orElseThrow();
    bot.choosePet(
        new PetLook(
            AssistantPetColor.SKY,
            AssistantPetHair.CURLY,
            AssistantPetHairColor.GINGER,
            AssistantPetGlasses.ROUND),
        PET_JPEG,
        T0.plusSeconds(1));
    bots.save(bot);

    Bot again = bots.findById(id).orElseThrow();
    again.changeAvatar("https://example.com/me.png", T0.plusSeconds(2));
    bots.save(again);

    Bot reloaded = bots.findById(id).orElseThrow();
    assertThat(reloaded.avatarPet()).isEmpty();
    assertThat(reloaded.avatarLook()).isEmpty();
    assertThat(reloaded.avatarUrl()).contains("https://example.com/me.png");
  }

  private BotId seed() {
    UserId owner = UserId.of("u_pet_" + System.nanoTime());
    users.save(User.newSignup(owner, Email.of(owner.value() + "@example.com"), T0));
    BotId id = BotId.of("b_pet_" + System.nanoTime());
    bots.save(Bot.create(id, owner, "Luna", "personality", T0));
    return id;
  }
}
