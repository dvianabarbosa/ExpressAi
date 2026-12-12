package com.expressai.application.port.out;

/** Subscribes this Tech Provider app to a client's WhatsApp Business Account (WABA) during
 *  Coexistence onboarding, so the WABA's webhooks (inbound {@code messages} plus the Coexistence
 *  fields {@code smb_message_echoes}, {@code smb_app_state_sync}, {@code history}) reach our
 *  endpoint and our system-user token can operate on the account. Maps to
 *  {@code POST /<waba-id>/subscribed_apps}. */
public interface WabaAppSubscriptionGateway {

  /** Subscribes our app to the given WABA. Idempotent on Meta's side — re-subscribing is a no-op. */
  void subscribeApp(String wabaId);

  /** Unsubscribes our app from the given WABA so its webhooks stop reaching us — the reverse of
   *  {@link #subscribeApp}, used when an owner disconnects their number. Maps to
   *  {@code DELETE /<waba-id>/subscribed_apps}. Idempotent on Meta's side — unsubscribing an app
   *  that isn't subscribed is a no-op. */
  void unsubscribeApp(String wabaId);

  /** Whether our app is currently among the WABA's subscribed apps — Meta delivers the WABA's
   *  webhooks only to subscribed apps, so {@code false} means no inbound for any number on it.
   *  Maps to {@code GET /<waba-id>/subscribed_apps}. Throws when Graph refuses the read (e.g.
   *  100/33 once the WABA is no longer shared with our system user). */
  boolean isAppSubscribed(String wabaId);
}
