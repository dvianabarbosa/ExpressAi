package com.expressai.web.instance;

import java.util.List;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Which provider-backed features this instance has credentials for, so the dashboard can disable
 * the matching controls with an explanation instead of letting them fail at runtime.
 *
 * <p>Each value is computed from whether the configuration is present, never by calling the
 * provider, and the body carries booleans only: no id, hostname, key or secret ever leaves here.
 * Authenticated like every other {@code /api} route that is not explicitly public.
 */
@RestController
@RequestMapping("/api/instance")
public class InstanceFeaturesController {

  private final Environment env;

  public InstanceFeaturesController(Environment env) {
    this.env = env;
  }

  @GetMapping("/features")
  public FeaturesResponse features() {
    boolean whatsapp = present(
        "expressai.whatsapp.waba.access-token",
        "expressai.whatsapp.embedded-signup.app-id",
        "expressai.whatsapp.embedded-signup.app-secret",
        "expressai.whatsapp.embedded-signup.config-id");
    boolean instagram = env.getProperty("expressai.features.instagram-enabled", Boolean.class, true)
        && present(
            "expressai.instagram.app-id",
            "expressai.instagram.app-secret",
            "expressai.instagram.redirect-uri");
    boolean google = present("expressai.google.client-id", "expressai.google.client-secret");
    boolean stripeConnect = present(
        "expressai.stripe.api-key",
        "expressai.stripe.connect-client-id",
        "expressai.stripe.oauth-redirect-url");
    // Voice rides on WhatsApp calling pointed at the operator's LiveKit SIP endpoint.
    boolean voice = whatsapp && present("expressai.voice.sip.hostname");
    boolean objectStorage = present(
        "expressai.s3.access-key-id",
        "expressai.s3.secret-access-key",
        "expressai.s3.region",
        "expressai.s3.bucket");
    boolean platformMail = present("expressai.mail.from");
    PlatformAi platformAi = new PlatformAi(
        present("expressai.ai.anthropic.api-key"),
        present("expressai.ai.openai.api-key"),
        present("expressai.instagram-lab.gemini-api-key"));
    return new FeaturesResponse(
        whatsapp, present("expressai.manager.phone-number-id", "expressai.manager.number"),
        instagram, google, stripeConnect, voice, objectStorage, platformMail, platformAi);
  }

  private boolean present(String... keys) {
    return List.of(keys).stream().allMatch(k -> !env.getProperty(k, "").isBlank());
  }

  public record FeaturesResponse(
      boolean whatsapp,
      boolean managerWhatsapp,
      boolean instagram,
      boolean google,
      boolean stripeConnect,
      boolean voice,
      boolean objectStorage,
      boolean platformMail,
      PlatformAi platformAi) {}

  /** The instance's AI keys, per provider. Without one that provider's AI features are off. */
  public record PlatformAi(boolean anthropic, boolean openai, boolean gemini) {}
}
