package com.expressai.application.port.out;

/** Meta Cloud API calls that only exist for a number in Coexistence mode. */
public interface WhatsappCoexistenceGateway {

  /** {@code POST /{phone_number_id}/smb_app_data {sync_type: smb_app_state_sync}}: asks Meta to
   *  replay the phone's whole address book through the {@code smb_app_state_sync} webhook.
   *  Meta allows it once per onboarding cycle; a refusal is a normal outcome, not a bug.
   *  @throws CoexistenceSyncException carrying Meta's message */
  void requestContactSync(String phoneNumberId);
}
