package com.expressai.application.port.out;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Account link and its one outstanding handshake. No whole-row save of a live link. */
public interface ManagerLinks {
  record Link(UserId userId, String phone, Instant verifiedAt, Instant inbound, BotId active,
      String phoneId) {
    public Link(UserId userId, String phone, Instant verifiedAt, Instant inbound, BotId active) {
      this(userId, phone, verifiedAt, inbound, active, null);
    }
    @Override public String toString() { return "Manager link"; }
  }
  record Pending(UserId userId, String phone, String phoneId) {
    public Pending(UserId userId, String phone) { this(userId, phone, null); }
    @Override public String toString() { return "Pending manager link"; }
  }
  record Choice(String text) {}

  /** Immutable view. Every code, claim and route belongs to this physical receiver. */
  ManagerLinks on(String phoneId);
  boolean managerDigits(String digits);
  Optional<Link> byUser(UserId id);
  Optional<Link> byPhone(String phone);
  void mint(UserId id, String hash, Instant expires);
  boolean active(String hash, Instant now);
  boolean firstEligible(UserId user);
  Optional<UserId> firstCode(String hash, String phone, Instant now, Instant inbound,
      java.util.function.Predicate<UserId> serves);

  /** @param number digits the new assistant will answer on, or null until told */
  record Setup(String name, String number, String language) {
    @Override public String toString() { return "Manager setup"; }
  }
  Setup setup(Link link);
  void setup(Link link, Setup answers);

  boolean stage(String hash, String phone, String tokenHash, Instant now, Instant inbound,
      Consumer<UserId> mail);
  Optional<Pending> pending(String tokenHash, Instant now);
  boolean confirm(String tokenHash, Instant now, BiConsumer<Pending, Optional<Link>> teardown);
  Optional<Link> unlink(UserId id, Link expected, Consumer<Link> teardown);
  boolean touch(Link link, Instant at);
  boolean hold(Link link, String text, Instant at);
  Optional<Choice> choose(Link link, BotId bot, Instant now);

  void retainWaba(String wabaId);
  Optional<String> managerWaba();
  boolean protectedEvent(String phoneId, String digits, String hash, Instant at);
  void observe(String hash, Link current);

  /** Routing survives a rollback of the separate work transaction. */
  void remember(String hash, Link link);
  boolean routed(String hash);
  boolean past(String phone, Instant at);
  /** Commit the window and held notifications first. Claim, selection and enqueue then form
   * one retryable transaction on the same verification generation. */
  void process(String hash, Link link, Runnable prepare, Runnable flush, Consumer<Link> work);
  boolean complete(String hash, Link link);
  void defer(String hash, String effect);
  Optional<String> deferred(String hash);
  boolean retried(String hash);

  boolean admitEmployee(BotId bot, String sender, String phone, Instant verifiedAt);

  /** Serialize an owner write with both kinds of link teardown. */
  <T> T withBotLock(BotId bot, java.util.function.Supplier<T> action);
}
