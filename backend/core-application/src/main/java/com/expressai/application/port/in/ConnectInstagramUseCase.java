package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;

/** Completes Business Login for Instagram: exchanges the authorization code for a long-lived
 *  token, subscribes the app to the account's message webhooks and binds the account to the bot. */
public interface ConnectInstagramUseCase {

  /** Pre-flight for the authorize redirect: the bot must exist, belong to the requester and hold
   *  the INSTAGRAM capability. Throws the same exceptions {@link #connect} would. */
  void assertCanConnect(UserId requesterId, BotId botId);

  /** @throws IllegalStateException when the Instagram account is already bound to another bot. */
  Bot connect(Command command);

  /** {@code redirectUri} must be the exact value used in the authorize URL — Meta rejects the
   *  code exchange otherwise. */
  record Command(UserId requesterId, BotId botId, String code, String redirectUri) {}
}
