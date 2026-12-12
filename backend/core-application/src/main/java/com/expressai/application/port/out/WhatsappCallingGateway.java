package com.expressai.application.port.out;

/** Meta Cloud API calling settings on a bot's own phone number: voicemail, and the call button
 *  itself. Every call is documented with its traps in {@code docs/self-hosting/voice.md}
 *  ("Configuring voicemail", "Enabling / disabling calling on the Meta side"). Never reuse
 *  {@code WhatsappGateway.uploadMedia} for the announcement: it sends a {@code type} form field,
 *  which Meta rejects alongside {@code use_case}, and it cannot carry {@code use_case} — without
 *  which the file expires after 30 days and the setting silently dies with it. */
public interface WhatsappCallingGateway {

  /** Uploads an Ogg/OPUS announcement with {@code use_case=CALL_VOICEMAIL_ANNOUNCEMENT}.
   *  @return the media id Meta assigned
   *  @throws VoicemailProvisioningException carrying Meta's message */
  String uploadVoicemailAnnouncement(String phoneNumberId, byte[] oggOpus);

  /** Writes only the {@code calling.voicemail} field (ENABLED, REJECT + TIMEOUT). Meta merges per
   *  top-level {@code calling} field, so status / sip / call_hours / audio are untouched.
   *  @throws VoicemailProvisioningException carrying Meta's message */
  void enableVoicemail(String phoneNumberId, String mediaId, int timeoutSeconds);

  /** Turns the call button on and routes calls to the platform's SIP server (the LiveKit
   *  ingress): {@code calling.status ENABLED} with the SDES / G.711 / SIP settings proven on
   *  2026-08-05 and call hours open around the clock in {@code timezoneId}. Leaves
   *  {@code calling.voicemail} untouched (Meta merges per top-level calling field).
   *  @throws VoicemailProvisioningException carrying Meta's message */
  void enableCalling(String phoneNumberId, String timezoneId);

  /** Turns the call button off: {@code calling.status DISABLED}, nothing else.
   *  @throws VoicemailProvisioningException carrying Meta's message */
  void disableCalling(String phoneNumberId);
}
