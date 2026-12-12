package com.expressai.application.product;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Deployment-wide product flavor, selected by the {@code PRODUCT_FLAVOR} env var
 * ({@code expressai.product.flavor}). {@link ProductFlavor#EXPRESSAI} keeps today's behavior
 * unchanged. {@link ProductFlavor#HR} turns the deployment into HRExpress: bots are created with
 * the fixed HR-assistant prompt from {@code product/hr-system-prompt.md} (the bot's name is
 * interpolated for {@code {{botName}}}), category {@link BotCategory#HR} — which lets the existing
 * {@code AutomationDefinition.appliesTo} gate hide food-vertical automations — and the generic
 * capabilities HR bots should have. Owner edits to personality/category are dropped, so in an HR
 * deployment (which starts on a fresh database) every bot provably carries the platform prompt;
 * company-specific grounding stays in knowledge documents, which remain owner-editable.
 */
@Component
public final class ProductFlavorPolicy {

  private static final String HR_PROMPT_RESOURCE = "/product/hr-system-prompt.md";
  private static final String BOT_NAME_PLACEHOLDER = "{{botName}}";

  /** Generic capabilities provisioned to every HR bot at creation. SURVEYS matches the surveys
   *  feature's capability key; it is inert until that feature is deployed. */
  private static final List<String> HR_CREATION_CAPABILITIES = List.of("SURVEYS");

  private final ProductFlavor flavor;
  private final String hrPersonalityTemplate;

  public ProductFlavorPolicy(@Value("${expressai.product.flavor:EXPRESSAI}") String flavor) {
    this.flavor = parse(flavor);
    this.hrPersonalityTemplate = loadResource(HR_PROMPT_RESOURCE);
  }

  public ProductFlavor flavor() {
    return flavor;
  }

  /** Whether the bot's personality (system prompt) and category are platform-fixed. When true,
   *  owner patches to either field are dropped by {@code UpdateBotSettingsService}. */
  public boolean botIdentityLocked() {
    return flavor == ProductFlavor.HR;
  }

  /** Personality to store on a newly created bot: the owner's text in EXPRESSAI; in HR the fixed
   *  HR-assistant prompt (whatever the request carried is ignored). */
  public String creationPersonality(String requestedPersonality, String botName) {
    if (flavor != ProductFlavor.HR) {
      return requestedPersonality;
    }
    return hrPersonalityTemplate.replace(BOT_NAME_PLACEHOLDER, botName);
  }

  /** Applies flavor defaults right after {@code Bot.create}: no-op in EXPRESSAI; in HR assigns
   *  {@link BotCategory#HR} and provisions the HR capability set. */
  public void applyCreationDefaults(Bot bot, Instant now) {
    if (flavor != ProductFlavor.HR) {
      return;
    }
    bot.setCategory(BotCategory.HR, now);
    bot.setCapabilities(HR_CREATION_CAPABILITIES, now);
  }

  private static ProductFlavor parse(String value) {
    String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    if (normalized.isEmpty()) {
      return ProductFlavor.EXPRESSAI;
    }
    try {
      return ProductFlavor.valueOf(normalized);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(
          "Unknown expressai.product.flavor '" + value + "' — expected EXPRESSAI or HR", e);
    }
  }

  private static String loadResource(String path) {
    try (InputStream in = ProductFlavorPolicy.class.getResourceAsStream(path)) {
      if (in == null) {
        throw new IllegalStateException("Missing classpath resource " + path);
      }
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException("Failed to read classpath resource " + path, e);
    }
  }
}
