package com.expressai.application.port.out;

import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

public interface ManagerPool {
  record Line(String phoneId, String digits, String wabaId) {
    @Override public String toString() { return "Manager line"; }
  }
  /** The newest invitation of the last seven days that Meta did not deliver. */
  record Refusal(String reason, Instant at) {}
  record Entry(String phoneId, String wabaId, String digits, int capacity, int used,
      String templateStatus, String startStatus, Refusal lastRefusal) {
    public Entry(String phoneId, String wabaId, String digits, int capacity, int used) {
      this(phoneId, wabaId, digits, capacity, used, null, null, null);
    }
    @Override public String toString() { return "Manager number"; }
  }
  record Account(String userId, String email, String phoneId, boolean waiting) {
    @Override public String toString() { return "Manager account"; }
  }

  Optional<Line> assigned(UserId user);
  /** The number the next account would get. Reserves nothing. */
  Optional<Line> free();
  boolean reserved(String phoneId);
  List<String> subscriptions();
  List<Entry> entries();
  List<Account> accounts();
  boolean configured();

  void reserve(Line line);
  void cancel(String phoneId);
  /** @param user served first, or null. The rest of the capacity goes to the waiting accounts. */
  void publish(Line line, int capacity, UserId user);
  void remove(String phoneId);
  void capacity(String phoneId, int capacity);
  void assign(UserId user, String phoneId);
  Runnable unassign(UserId user, String phoneId, Supplier<Runnable> unlink);
  /** Returns true only for the caller that claimed the waiting email. */
  boolean request(UserId user);
  void retryNotice(UserId user);
}
