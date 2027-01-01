package com.expressai.application.port.out;

import com.expressai.application.port.in.ManagerStartUseCase.Result;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ManagerStarts {
  record Waiting(long id, String phone) {
    @Override public String toString() { return "Waiting start " + id; }
  }
  /** @param result null for a phone that is never written to: a customer's, or blocked
   *  @param item what is left to send, or null when this phone needs nothing now */
  record Opening(Result result, Waiting item, boolean firstInQueue) {}
  /** @param invited the buttons were not answered yet */
  record Step(long id, boolean invited, boolean codeSent) {}

  Opening open(String phone, Instant now);
  List<Waiting> waiting();
  /** Somebody was written to from this number lately and may still take it. */
  boolean courting(String receiver, Instant now);
  /** Commit before returning the exclusive right to send. */
  boolean claim(Waiting item, String receiver, String tokenHash, Instant now);
  /** The first press of this start's own button. Later ones change nothing. */
  boolean join(String receiver, String phone, String tokenHash, Instant now);
  Optional<Step> step(String receiver, String phone, Instant now);
  /** One more answer to this phone, unless it had enough: another bot may be on that line. */
  boolean reply(long id, int most);
  boolean mailing(long id, String email, String codeHash, Instant now);
  void mailFailed(long id);
  /** Uses the code up and returns the proven address. */
  Optional<String> prove(long id, String codeHash, Instant now);
  /** The first link of an account that holds this number. Ends the start. */
  boolean link(UserId user, String receiver, String phone, Instant now, Instant inbound);
  void end(String phone);
}
