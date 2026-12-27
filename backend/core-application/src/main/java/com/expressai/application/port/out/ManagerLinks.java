package com.expressai.application.port.out;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Account link and its one outstanding handshake. No whole-row save of a live link. */
public interface ManagerLinks {
  record Link(UserId userId, String phone, Instant verifiedAt, Instant inbound, BotId active) {}
  record Pending(UserId userId, String phone) {}
  record Choice(String text) {}

  Optional<Link> byUser(UserId id);
  Optional<Link> byPhone(String phone);
  void mint(UserId id, String hash, Instant expires);
  boolean active(String hash, Instant now);
  boolean stage(String hash, String phone, String tokenHash, Instant now, Consumer<UserId> mail);
  Optional<Pending> pending(String tokenHash, Instant now);
  boolean confirm(String tokenHash, Instant now, BiConsumer<Pending, Optional<Link>> teardown);
  Optional<Link> unlink(UserId id, Link expected, Consumer<Link> teardown);
  boolean touch(Link link, Instant at);
  boolean hold(Link link, String text, Instant at);
  Optional<Choice> choose(Link link, BotId bot, Instant now);
}
