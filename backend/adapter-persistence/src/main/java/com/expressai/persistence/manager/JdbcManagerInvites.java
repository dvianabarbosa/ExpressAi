package com.expressai.persistence.manager;

import static com.expressai.application.service.support.LinkTokens.sha256Hex;
import static com.expressai.application.service.support.PhoneNumbers.masked;

import com.expressai.application.port.in.ManagerInviteUseCase.State;
import com.expressai.application.port.out.ManagerInvites;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.id.UserId;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class JdbcManagerInvites implements ManagerInvites {
  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final ManagerLinks links;

  public JdbcManagerInvites(JdbcTemplate db, PlatformTransactionManager transactions, ManagerLinks links) {
    this.db = db;
    this.tx = new TransactionTemplate(transactions);
    this.links = links;
  }

  @Override public Snapshot current(UserId user, Instant now) {
    return db.query("""
        SELECT l.phone, i.state, i.masked_phone FROM users u
        LEFT JOIN account_manager_links l ON l.user_id=u.id
        LEFT JOIN manager_invitations i ON i.user_id=u.id
          AND (i.expires_at IS NULL OR i.expires_at>?)
        WHERE u.id=?
        """, (r, i) -> {
          if (r.getString(1) != null) return new Snapshot(State.LINKED, masked(r.getString(1)));
          return new Snapshot(r.getString(2) == null ? State.NONE : State.valueOf(r.getString(2)),
              r.getString(3));
        }, Timestamp.from(now), user.value()).getFirst();
  }

  private boolean lock(UserId user, String phone) {
    if (db.queryForList("SELECT id FROM users WHERE id=? FOR UPDATE", String.class,
        user.value()).isEmpty()) return false;
    JdbcManagerLinks.lockPhone(db, phone);
    return true;
  }

  private boolean exists(String query, Object... args) {
    return db.queryForObject("SELECT EXISTS(" + query + ")", Boolean.class, args);
  }

  private boolean unavailable(String phone) {
    return exists("SELECT FROM account_manager_links WHERE phone=?", phone)
        || exists("SELECT FROM manager_invitation_blocks WHERE phone_hash=?", sha256Hex(phone));
  }

  private static AssistantConflictException refused(String code) {
    return new AssistantConflictException(code, "Cannot send manager invitation.");
  }

  /** Preflight before allocation. Both opt-in and claim repeat this under the two locks. */
  @Override public void check(UserId user, String phone, Instant now) {
    if (!phone.matches("[1-9][0-9]{1,14}")) throw refused("manager_invalid_phone");
    if (exists("SELECT FROM account_manager_links WHERE user_id=?", user.value())) {
      throw refused("manager_already_linked");
    }
    if (exists("SELECT FROM bots WHERE user_id=?", user.value())) throw refused("manager_has_assistant");
    if (links.managerDigits(phone)) throw refused("manager_own_number");
    if (unavailable(phone)) throw refused("manager_phone_unavailable");
    Timestamp since = Timestamp.from(now.minusSeconds(86400));
    if (exists("""
        SELECT FROM manager_invitation_sends WHERE user_id=? AND claimed_at>? AND refusal IS NULL OFFSET 4
        """, user.value(), since)
        // Refused tries are free, not endless: each one is a call to Meta.
        || exists("SELECT FROM manager_invitation_sends WHERE user_id=? AND claimed_at>? OFFSET 19",
            user.value(), since)) throw refused("manager_account_limit");
    if (exists("""
        SELECT FROM manager_invitation_sends WHERE phone_hash=? AND claimed_at>? AND refusal IS NULL OFFSET 4
        """, sha256Hex(phone), since)) throw refused("manager_phone_limit");
  }

  @Override public Optional<Waiting> optIn(UserId user, String phone, Instant now, boolean pending) {
    return tx.execute(status -> {
      if (!lock(user, phone)) throw refused("manager_unavailable");
      check(user, phone, now);
      if (pending) throw refused("manager_template_pending");
      // A repeated submit while the same buttons are live cannot invalidate them.
      if (exists("""
          SELECT FROM manager_invitations WHERE user_id=? AND phone_hash=? AND state='SENT'
            AND expires_at>?
          """, user.value(), sha256Hex(phone), Timestamp.from(now))) return Optional.empty();
      db.update("DELETE FROM manager_invitations WHERE user_id=?", user.value());
      long id = db.queryForObject("""
          INSERT INTO manager_invitations(user_id,phone,phone_hash,masked_phone,opted_in_at,state)
          VALUES (?,?,?,?,?,'WAITING') RETURNING id
          """, Long.class, user.value(), phone, sha256Hex(phone), masked(phone), Timestamp.from(now));
      return Optional.of(new Waiting(id, user, phone));
    });
  }

  @Override public List<Waiting> waiting() {
    return db.query("""
        SELECT id,user_id,phone FROM manager_invitations WHERE state='WAITING' ORDER BY id
        """, (r, i) -> new Waiting(r.getLong(1), UserId.of(r.getString(2)), r.getString(3)));
  }

  @Override public boolean claim(Waiting item, String receiver, String tokenHash, Instant now,
      BooleanSupplier serves) {
    return tx.execute(status -> {
      UserId user = item.user();
      if (!lock(user, item.phone()) || !exists("""
          SELECT FROM manager_invitations WHERE id=? AND user_id=? AND phone=? AND state='WAITING'
          """, item.id(), user.value(), item.phone())) return false;
      if (!JdbcManagerLinks.eligible(db, user, receiver) || !serves.getAsBoolean()) return false;
      check(user, item.phone(), now);
      if (db.update("""
          UPDATE manager_invitations SET phone=null, state='SENT', phone_id=?, token_hash=?, expires_at=?
          WHERE id=? AND state='WAITING'
          """, receiver, tokenHash, Timestamp.from(now.plusSeconds(7 * 86400)), item.id()) != 1) {
        return false;
      }
      db.update("""
          INSERT INTO manager_invitation_sends(invitation_id,user_id,phone_hash,phone_id,token_hash,
            opted_in_at,claimed_at)
          SELECT id,user_id,phone_hash,phone_id,token_hash,opted_in_at,? FROM manager_invitations WHERE id=?
          """, Timestamp.from(now), item.id());
      return true;
    });
  }

  @Override public void fail(long id, State expected) {
    db.update("""
        UPDATE manager_invitations SET state='FAILED',phone=null,token_hash=null,expires_at=null
        WHERE id=? AND state=?
        """, id, expected.name());
  }

  @Override public void accepted(long id, String messageHash) {
    tx.executeWithoutResult(status -> {
      db.update("UPDATE manager_invitations SET message_hash=? WHERE id=? AND state='SENT'",
          messageHash, id);
      // Kept here too: the owner may have tried another phone before the refusal arrives.
      db.update("UPDATE manager_invitation_sends SET message_hash=? WHERE invitation_id=?",
          messageHash, id);
    });
  }

  @Override public void refused(long id, String reason) {
    tx.executeWithoutResult(status -> {
      fail(id, State.SENT);
      // A visitor's send is booked under the negated id of their start.
      if (id < 0) db.update("DELETE FROM manager_starts WHERE id=? AND state='SENT'", -id);
      db.update("UPDATE manager_invitation_sends SET refusal=? WHERE invitation_id=? AND refusal IS NULL",
          reason, id);
    });
  }

  @Override public void deliveryFailed(String receiver, String messageHash, String reason) {
    db.queryForList("SELECT invitation_id FROM manager_invitation_sends WHERE phone_id=? AND message_hash=?",
        Long.class, receiver, messageHash).forEach(id -> refused(id, reason));
  }

  @Override public Optional<Answer> answer(String receiver, String phone, String tokenHash,
      boolean join, String codeHash, Instant now, Instant inbound, Predicate<UserId> serves) {
    String hash = sha256Hex(phone);
    if (!join) return decline(receiver, phone, hash, tokenHash);
    return tx.execute(status -> {
      var candidate = db.queryForList("""
          SELECT user_id FROM manager_invitations WHERE phone_id=? AND phone_hash=?
            AND token_hash=? AND state='SENT' AND expires_at>?
          """, String.class, receiver, hash, tokenHash, Timestamp.from(now));
      if (candidate.isEmpty()) return Optional.empty();
      UserId user = UserId.of(candidate.getFirst());
      if (!lock(user, phone) || unavailable(phone)) return Optional.empty();
      var ids = db.queryForList("""
          SELECT id FROM manager_invitations WHERE user_id=? AND phone_id=? AND phone_hash=?
            AND token_hash=? AND state='SENT' AND expires_at>? FOR UPDATE
          """, Long.class, user.value(), receiver, hash, tokenHash, Timestamp.from(now));
      if (ids.isEmpty()) return Optional.empty();
      if (!JdbcManagerLinks.eligible(db, user, receiver) || !serves.test(user)
          || links.managerDigits(phone)
          || exists("SELECT FROM account_manager_links WHERE user_id=?", user.value())) {
        return Optional.empty();
      }
      if (!JdbcManagerLinks.firstEligible(db, user)) {
        fail(ids.getFirst(), State.SENT);
        return Optional.of(new Answer(user, Outcome.HAS_ASSISTANT));
      }
      if (codeHash != null) {
        // The buttons stay live, so the same one asks for another code.
        JdbcManagerLinks.code(db, user, receiver, codeHash, now.plusSeconds(900));
        return Optional.of(new Answer(user, Outcome.CODE_NEEDED));
      }
      if (!JdbcManagerLinks.firstLink(db, user, receiver, phone, now, inbound)) return Optional.empty();
      return Optional.of(new Answer(user, Outcome.JOINED));
    });
  }

  /** Works on every message sent, also once its account has moved on to another number. */
  private Optional<Answer> decline(String receiver, String phone, String hash, String tokenHash) {
    return tx.execute(status -> {
      JdbcManagerLinks.lockPhone(db, phone);
      var sent = db.queryForList("""
          SELECT invitation_id FROM manager_invitation_sends
          WHERE phone_id=? AND phone_hash=? AND token_hash=?
          """, Long.class, receiver, hash, tokenHash);
      if (sent.isEmpty() || unavailable(phone)) return Optional.empty();
      db.update("INSERT INTO manager_invitation_blocks VALUES (?)", hash);
      db.update("DELETE FROM manager_starts WHERE phone=?", phone);
      db.update("""
          UPDATE manager_invitations SET state=CASE WHEN id=? THEN 'DECLINED' ELSE 'FAILED' END,
            phone=null,token_hash=null,expires_at=null
          WHERE phone_hash=? AND state IN ('WAITING','SENT')
          """, sent.getFirst(), hash);
      return Optional.of(new Answer(null, Outcome.DECLINED));
    });
  }

  @Override public Hint hint(String receiver, String phone, Instant now) {
    String hash = sha256Hex(phone);
    if (!exists("""
        SELECT FROM manager_invitations WHERE phone_id=? AND phone_hash=?
          AND state='SENT' AND expires_at>?
        """, receiver, hash, Timestamp.from(now))) return Hint.NONE;
    return db.update("""
        INSERT INTO manager_invitation_hints VALUES (?,?)
        ON CONFLICT(phone_hash) DO UPDATE SET reminded_at=excluded.reminded_at
        WHERE manager_invitation_hints.reminded_at<=?
        """, hash, Timestamp.from(now), Timestamp.from(now.minusSeconds(3600))) == 1
        ? Hint.REMIND : Hint.SILENT;
  }

  @Scheduled(cron = "0 45 4 * * *")
  public void purge() {
    db.update("DELETE FROM manager_invitation_hints WHERE reminded_at<now()-interval '1 day'");
    db.update("DELETE FROM manager_invitation_sends WHERE claimed_at<now()-interval '90 days'");
    db.update("DELETE FROM manager_invitations WHERE expires_at<=now()");
  }
}
