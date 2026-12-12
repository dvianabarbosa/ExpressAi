package com.expressai.domain.enums;

/** Lifecycle of a bot.
 *  <ul>
 *    <li>{@link #CREATED} — provisioned but not yet bound to a WhatsApp phone number.</li>
 *    <li>{@link #CONNECTED} — bound to a WABA {@code phone_number_id} and able to send/
 *        receive messages.</li>
 *    <li>{@link #DISCONNECTED} — was CONNECTED but the owner unbound the number (our app was
 *        unsubscribed from the WABA and the binding cleared). The bot keeps its config and
 *        conversations and can be reconnected via Embedded Signup.</li>
 *  </ul>
 *  WABA numbers are pre-provisioned in Meta Business Manager, so a freshly {@code CREATED} bot is
 *  considered live as soon as a number is attached. {@code DISCONNECTED} is the explicit reverse of
 *  that binding — distinguished from {@code CREATED} so the UI can show "disconnected" rather than
 *  "never connected". */
public enum BotStatus {
  CREATED,
  CONNECTED,
  DISCONNECTED;
}
