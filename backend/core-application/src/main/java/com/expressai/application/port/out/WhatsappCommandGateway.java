package com.expressai.application.port.out;

import java.util.List;

/**
 * Outbound port for the WhatsApp "conversational automation" <em>commands</em> of a business phone
 * number — the autocomplete list customers see when they type {@code /} in the chat. Backed by the
 * Graph API on the phone number: {@code GET /<phone-number-id>?fields=conversational_automation}
 * and {@code POST /<phone-number-id>/conversational_automation}.
 *
 * <p>Commands are a pure UI hint (WhatsApp attaches no behaviour to them); the platform keeps them
 * in sync with the bot's survey trigger commands so dashboard-created surveys are discoverable
 * like manually-registered ones. Names are registered without the leading slash.
 */
public interface WhatsappCommandGateway {

  /** The commands currently registered on the phone number (empty when none). */
  List<Command> listCommands(String phoneNumberId);

  /** Replaces the phone number's full command list. Only the commands field is touched — the
   *  welcome-message and ice-breaker settings are left as they are. */
  void replaceCommands(String phoneNumberId, List<Command> commands);

  /** @param name without the leading slash, e.g. "encuesta"; @param description the hint shown
   *  next to the command in the autocomplete list. */
  record Command(String name, String description) {}
}
