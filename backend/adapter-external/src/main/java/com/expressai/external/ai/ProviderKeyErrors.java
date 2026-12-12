package com.expressai.external.ai;

import com.expressai.application.spend.AiCredential;
import com.expressai.application.spend.AiCredentials;
import com.expressai.application.spend.AiKeyUnavailableException;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.PaidBy;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClientResponseException;

/** Tells a provider refusing the owner's key apart from a provider having a bad moment (spec
 *  ai-provider-keys, design D3). Only the listed status/body pairs mark a key failing: a 5xx, a
 *  timeout or a rate-limit 429 never does, so a good key is not switched off by a blip. */
public final class ProviderKeyErrors {

  private static final Logger log = LoggerFactory.getLogger(ProviderKeyErrors.class);

  private ProviderKeyErrors() {}

  /** The reason the provider refused the key, or empty when the response is not a key failure.
   *  {@code body} may be null; it is only searched, never logged. */
  public static Optional<AiKeyFailureReason> classify(AiProvider provider, int status,
      String body) {
    String text = body == null ? "" : body.toLowerCase(Locale.ROOT);
    return switch (provider) {
      case ANTHROPIC -> {
        if (status == 401) yield Optional.of(AiKeyFailureReason.INVALID_KEY);
        if (status == 403) yield Optional.of(AiKeyFailureReason.PERMISSION);
        if (status == 400 && text.contains("credit balance")) {
          yield Optional.of(AiKeyFailureReason.NO_CREDIT);
        }
        yield Optional.empty();
      }
      case OPENAI -> {
        if (status == 401) yield Optional.of(AiKeyFailureReason.INVALID_KEY);
        if (status == 429 && text.contains("insufficient_quota")) {
          yield Optional.of(AiKeyFailureReason.NO_CREDIT);
        }
        yield Optional.empty();
      }
      case GEMINI -> {
        if (status == 400 && text.contains("api_key_invalid")) {
          yield Optional.of(AiKeyFailureReason.INVALID_KEY);
        }
        if (status == 403) yield Optional.of(AiKeyFailureReason.PERMISSION);
        yield Optional.empty();
      }
    };
  }

  /** Runs one provider request. When it was made with the owner's key and the provider refused
   *  that key, the key is marked failing and {@link AiKeyUnavailableException} is thrown: the call
   *  is never retried on the platform key. Every other failure propagates unchanged.
   *
   *  <p>Nothing here logs the key, the request or the provider's response text. */
  public static <T> T call(AiProvider provider, AiCredentials credentials,
      AiCredential credential, Supplier<T> request) {
    try {
      return request.get();
    } catch (RestClientResponseException ex) {
      if (credential.paidBy() == PaidBy.OWNER) {
        classify(provider, ex.getStatusCode().value(), ex.getResponseBodyAsString())
            .ifPresent(reason -> failKey(provider, credentials, reason,
                ex.getStatusCode().value()));
      }
      throw ex;
    }
  }

  private static void failKey(AiProvider provider, AiCredentials credentials,
      AiKeyFailureReason reason, int status) {
    credentials.markFailing(provider, reason);
    log.warn("[ai-keys] {} refused the owner's key (HTTP {}, {}); the key is marked failing",
        provider, status, reason);
    throw new AiKeyUnavailableException(provider);
  }
}
