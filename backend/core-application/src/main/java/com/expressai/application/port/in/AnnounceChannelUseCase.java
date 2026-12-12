package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.Connection;
import com.expressai.domain.enums.ConversationChannel;
import java.util.Set;

/** The assistant tells its owner that it now works on a channel or with a tool. Never fails the
 *  caller. */
public interface AnnounceChannelUseCase {

  /** One line naming everything in {@code connected}. */
  void announce(Bot bot, Set<Connection> connected);

  /** @param channel {@code WHATSAPP} or {@code INSTAGRAM} */
  default void announce(Bot bot, ConversationChannel channel) {
    announce(bot, Set.of(Connection.of(channel)));
  }
}
