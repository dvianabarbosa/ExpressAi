package com.expressai.application.port.out;

/**
 * Talks to Meta's Graph API to register a WhatsApp Business phone number with the Cloud API.
 * Without this call, Meta knows the number exists but won't route messages through the Cloud
 * API webhook even if everything else is configured.
 *
 * <p>The result type discriminates the actionable cases so callers (the startup runner, future
 * create-bot service) can update bot status sensibly.
 */
public interface WabaPhoneRegistrationGateway {

  /** Attempts {@code POST /<phoneNumberId>/register} with the supplied 2FA PIN. */
  RegistrationResult register(String phoneNumberId, String pin);

  enum RegistrationResult {
    /** Registration succeeded — the number is now controlled by the Cloud API. */
    OK,
    /** Number has 2FA enabled with a different PIN. User must disable 2FA in the WhatsApp
     *  Business app on the device, then we can re-register with our PIN. */
    PIN_MISMATCH,
    /** Token cannot see this phone number — wrong WABA / wrong app / token revoked. */
    NOT_AUTHORIZED,
    /** Meta is rate-limiting us; retry later. */
    RATE_LIMITED,
    /** Any other Graph API failure. Check logs. */
    UNKNOWN_ERROR
  }
}
