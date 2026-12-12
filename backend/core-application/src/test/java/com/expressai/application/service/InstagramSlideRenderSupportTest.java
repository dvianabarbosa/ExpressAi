package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.ImageGenerationGateway.InputImage;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class InstagramSlideRenderSupportTest {

  private static final Instant NOW = Instant.parse("2026-08-27T00:00:00Z");

  private static Bot botWithAvatar(String avatarUrl) {
    Bot bot = Bot.create(BotId.of("bot-1"), UserId.of("owner-1"), "Casa Ejemplo",
        "sharp, fast, pro", NOW);
    bot.changeAvatar(avatarUrl, NOW);
    return bot;
  }

  @Test
  void avatarInputAcceptsAWhitelistedRasterSubtype() {
    String base64 = Base64.getEncoder().encodeToString(new byte[] {1, 2, 3});
    Bot bot = botWithAvatar("data:image/png;base64," + base64);

    InputImage image = InstagramSlideRenderSupport.avatarInput(bot);

    assertThat(image).isNotNull();
    assertThat(image.mimeType()).isEqualTo("image/png");
  }

  @Test
  void avatarInputRejectsAnSvgAvatarRatherThanKillingGeneration() {
    // Finding 6: avatarInput previously accepted any image/* subtype. An svg data URL is not a
    // raster the image model can consume as a reference image — it must come back null (skip the
    // logo steer) rather than propagate a bad InputImage that fails every AI generation for this
    // bot.
    String svg = Base64.getEncoder().encodeToString(
        "<svg xmlns='http://www.w3.org/2000/svg'></svg>".getBytes());
    Bot bot = botWithAvatar("data:image/svg+xml;base64," + svg);

    assertThat(InstagramSlideRenderSupport.avatarInput(bot)).isNull();
  }

  @Test
  void avatarInputReturnsNullWhenThereIsNoAvatar() {
    Bot bot = Bot.create(BotId.of("bot-1"), UserId.of("owner-1"), "Casa Ejemplo",
        "sharp, fast, pro", NOW);

    assertThat(InstagramSlideRenderSupport.avatarInput(bot)).isNull();
  }

  @Test
  void exactTextFansSceneTextLinesOutAfterThePrimaryCopy() {
    var text = InstagramSlideRenderSupport.exactTextOf(java.util.Map.of(
        "headline", "Reserva desde el chat",
        "body", "Tu agente gestiona la agenda",
        "scene_text", "¿Qué te gustaría hacer?\nQuiero cambiar mi cita.\n\n¡Listo!",
        "design_brief", "split hero with chat vignette"));

    // Primary copy first, then each vignette line as its own string (blank lines dropped);
    // never the design brief — that travels as the request's brief, not as poster text.
    assertThat(text).containsExactly(
        "Reserva desde el chat",
        "Tu agente gestiona la agenda",
        "¿Qué te gustaría hacer?",
        "Quiero cambiar mi cita.",
        "¡Listo!");
  }

  @Test
  void exactTextIsUnchangedWhenThereIsNoSceneText() {
    var text = InstagramSlideRenderSupport.exactTextOf(java.util.Map.of(
        "headline", "Bravas", "price", "5€"));

    assertThat(text).containsExactly("Bravas", "5€");
  }
}
