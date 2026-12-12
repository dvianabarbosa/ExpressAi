package com.expressai.application.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ProductFlavorPolicyTest {

  private static final Instant NOW = Instant.parse("2026-07-02T12:00:00Z");

  private static Bot bot() {
    return Bot.create(BotId.of("bot-1"), UserId.of("user-1"), "Acme", "Friendly", NOW);
  }

  @Test
  void defaultsToExpressAiWhenBlank() {
    assertThat(new ProductFlavorPolicy("").flavor()).isEqualTo(ProductFlavor.EXPRESSAI);
    assertThat(new ProductFlavorPolicy(null).flavor()).isEqualTo(ProductFlavor.EXPRESSAI);
  }

  @Test
  void parsesFlavorCaseInsensitively() {
    assertThat(new ProductFlavorPolicy("hr").flavor()).isEqualTo(ProductFlavor.HR);
    assertThat(new ProductFlavorPolicy(" ExpressAI ").flavor()).isEqualTo(ProductFlavor.EXPRESSAI);
  }

  @Test
  void rejectsUnknownFlavor() {
    assertThatThrownBy(() -> new ProductFlavorPolicy("FOOD"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("FOOD");
  }

  @Test
  void expressAiFlavor_isPassthrough() {
    ProductFlavorPolicy policy = new ProductFlavorPolicy("EXPRESSAI");

    assertThat(policy.botIdentityLocked()).isFalse();
    assertThat(policy.creationPersonality("Friendly", "Acme")).isEqualTo("Friendly");

    Bot bot = bot();
    policy.applyCreationDefaults(bot, NOW);
    assertThat(bot.category()).isEqualTo(BotCategory.GENERAL);
    // Passthrough: the creation defaults from Bot.create are left untouched.
    assertThat(bot.capabilities())
        .containsExactly(
            Bot.CAPABILITY_INSTAGRAM, Bot.CAPABILITY_VOICE_CALLS, Bot.CAPABILITY_INTEGRATIONS);
  }

  @Test
  void hrFlavor_locksIdentityAndInterpolatesBotNameIntoFixedPrompt() {
    ProductFlavorPolicy policy = new ProductFlavorPolicy("HR");

    assertThat(policy.botIdentityLocked()).isTrue();

    String personality = policy.creationPersonality("ignored owner text", "Acme Corp");
    assertThat(personality).contains("HR assistant for Acme Corp");
    assertThat(personality).doesNotContain("{{botName}}");
    assertThat(personality).doesNotContain("ignored owner text");
  }

  @Test
  void hrFlavor_creationDefaultsSetHrCategoryAndCapabilities() {
    Bot bot = bot();

    new ProductFlavorPolicy("HR").applyCreationDefaults(bot, NOW);

    assertThat(bot.category()).isEqualTo(BotCategory.HR);
    assertThat(bot.capabilities()).containsExactly("SURVEYS");
  }
}
