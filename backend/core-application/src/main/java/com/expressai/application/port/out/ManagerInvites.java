package com.expressai.application.port.out;

import com.expressai.application.port.in.ManagerInviteUseCase.State;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

public interface ManagerInvites {
  record Snapshot(State state, String maskedPhone) {}
  record Waiting(long id, UserId user, String phone) {
    @Override public String toString() { return "Waiting invitation " + id; }
  }
  /** CODE_NEEDED: accepted on the phone, and linked only by the code mailed to the account. */
  enum Outcome { JOINED, CODE_NEEDED, DECLINED, HAS_ASSISTANT }
  record Answer(UserId user, Outcome outcome) {}
  enum Hint { NONE, REMIND, SILENT }

  void check(UserId user, String phone, Instant now);
  Snapshot current(UserId user, Instant now);
  Optional<Waiting> optIn(UserId user, String phone, Instant now, boolean pending);
  List<Waiting> waiting();
  /** Revalidate after locking, commit before returning the exclusive right to send. */
  boolean claim(Waiting item, String receiver, String tokenHash, Instant now, BooleanSupplier serves);
  void fail(long id, State expected);
  void accepted(long id, String messageHash);
  /** Meta said no to the claimed send: it reached nobody and does not use the daily budget. */
  void refused(long id, String reason);
  /** The same answer, arriving later for an accepted message. */
  void deliveryFailed(String receiver, String messageHash, String reason);
  /** @param codeHash kept for the account instead of linking now, or null to link at once */
  Optional<Answer> answer(String receiver, String phone, String tokenHash, boolean join,
      String codeHash, Instant now, Instant inbound, Predicate<UserId> serves);
  Hint hint(String receiver, String phone, Instant now);
}
