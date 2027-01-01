package com.expressai.persistence.manager;

import static com.expressai.application.service.support.LinkTokens.sha256Hex;

import com.expressai.application.port.in.ManagerStartUseCase.Result;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.ManagerStarts;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.id.UserId;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class JdbcManagerStarts implements ManagerStarts {
  /** Anyone can fill in the form, so the whole site has a ceiling, not only each phone. */
  private static final int SENDS_A_DAY = 50;
  private static final int QUEUE = 50;
  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final ManagerLinks links;

  public JdbcManagerStarts(JdbcTemplate db, PlatformTransactionManager transactions, ManagerLinks links) {
    this.db = db;
    this.tx = new TransactionTemplate(transactions);
    this.links = links;
  }

  private boolean exists(String query, Object... args) {
    return db.queryForObject("SELECT EXISTS(" + query + ")", Boolean.class, args);
  }

  private boolean unavailable(String phone) {
    return links.managerDigits(phone)
        || exists("SELECT FROM account_manager_links WHERE phone=?", phone)
        || exists("SELECT FROM manager_invitation_blocks WHERE phone_hash=?", sha256Hex(phone));
  }

  private static AssistantConflictException refused(String code) {
    return new AssistantConflictException(code, "Cannot start on WhatsApp.");
  }

  private void checkBudget(String phone, Instant now) {
    Timestamp since = Timestamp.from(now.minusSeconds(86400));
    if (exists("""
        SELECT FROM manager_invitation_sends WHERE phone_hash=? AND claimed_at>? AND refusal IS NULL OFFSET 4
        """, sha256Hex(phone), since)) throw refused("manager_phone_limit");
    // Refused ones count here: each is a call to Meta that a stranger caused.
    if (exists("SELECT FROM manager_invitation_sends WHERE invitation_id<0 AND claimed_at>? OFFSET "
        + (SENDS_A_DAY - 1), since)) throw refused("manager_start_busy");
  }

  @Override public Opening open(String phone, Instant now) {
    return tx.execute(status -> {
      JdbcManagerLinks.lockPhone(db, phone);
      int queued = db.queryForObject("SELECT count(*) FROM manager_starts WHERE state='WAITING'", Integer.class);
      if (unavailable(phone)) return new Opening(null, null, queued == 0);
      if (exists("SELECT FROM manager_starts WHERE phone=? AND state='WAITING'", phone)) {
        return new Opening(Result.WAITING, null, false);
      }
      // Also an invitation from the dashboard: two sets of buttons would confuse.
      if (exists("""
          SELECT FROM manager_invitation_sends WHERE phone_hash=? AND claimed_at>? AND refusal IS NULL
          """, sha256Hex(phone), Timestamp.from(now.minusSeconds(3600)))) {
        return new Opening(Result.SENT, null, false);
      }
      checkBudget(phone, now);
      if (queued >= QUEUE) throw refused("manager_start_busy");
      db.update("DELETE FROM manager_starts WHERE phone=?", phone);
      long id = db.queryForObject("""
          INSERT INTO manager_starts(phone,state,created_at) VALUES (?,'WAITING',?) RETURNING id
          """, Long.class, phone, Timestamp.from(now));
      return new Opening(Result.WAITING, new Waiting(id, phone), queued == 0);
    });
  }

  @Override public List<Waiting> waiting() {
    return db.query("SELECT id,phone FROM manager_starts WHERE state='WAITING' ORDER BY id",
        (r, i) -> new Waiting(r.getLong(1), r.getString(2)));
  }

  @Override public boolean courting(String receiver, Instant now) {
    return exists("""
        SELECT FROM manager_invitation_sends WHERE invitation_id<0 AND phone_id=? AND claimed_at>?
          AND refusal IS NULL
        """, receiver, Timestamp.from(now.minusSeconds(3600)));
  }

  @Override public boolean claim(Waiting item, String receiver, String tokenHash, Instant now) {
    return tx.execute(status -> {
      JdbcManagerLinks.lockPhone(db, item.phone());
      if (unavailable(item.phone())) {
        end(item.phone());
        return false;
      }
      checkBudget(item.phone(), now);
      if (!exists("""
          SELECT FROM manager_numbers n WHERE phone_id=? AND enabled AND (origin='SETTINGS'
            OR capacity > (SELECT count(*) FROM manager_assignments WHERE phone_id=n.phone_id))
          """, receiver) || db.update("""
          UPDATE manager_starts SET state='SENT',phone_id=?,token_hash=?,sent_at=? WHERE id=? AND state='WAITING'
          """, receiver, tokenHash, Timestamp.from(now), item.id()) != 1) return false;
      db.update("""
          INSERT INTO manager_invitation_sends(invitation_id,phone_hash,phone_id,token_hash,opted_in_at,claimed_at)
          SELECT -id,?,phone_id,token_hash,created_at,? FROM manager_starts WHERE id=?
          """, sha256Hex(item.phone()), Timestamp.from(now), item.id());
      return true;
    });
  }

  private static Timestamp live(Instant now) {
    return Timestamp.from(now.minusSeconds(7 * 86400));
  }

  @Override public boolean join(String receiver, String phone, String tokenHash, Instant now) {
    return db.update("""
        UPDATE manager_starts SET state='EMAIL'
        WHERE phone_id=? AND phone=? AND token_hash=? AND sent_at>? AND state='SENT'
        """, receiver, phone, tokenHash, live(now)) == 1;
  }

  @Override public Optional<Step> step(String receiver, String phone, Instant now) {
    return db.query("SELECT id,state FROM manager_starts WHERE phone_id=? AND phone=? AND sent_at>?",
        (r, i) -> new Step(r.getLong(1), "SENT".equals(r.getString(2)), "CODE".equals(r.getString(2))),
        receiver, phone, live(now)).stream().findFirst();
  }

  @Override public boolean reply(long id, int most) {
    return db.update("UPDATE manager_starts SET replies=replies+1 WHERE id=? AND replies<?", id, most) == 1;
  }

  @Override public boolean mailing(long id, String email, String codeHash, Instant now) {
    return db.update("""
        UPDATE manager_starts SET state='CODE',email=?,code_hash=?,code_expires_at=?,mails=mails+1
        WHERE id=? AND state<>'WAITING' AND mails<5
        """, email, codeHash, Timestamp.from(now.plusSeconds(900)), id) == 1;
  }

  @Override public void mailFailed(long id) {
    db.update("""
        UPDATE manager_starts SET state='EMAIL',code_hash=null,code_expires_at=null WHERE id=? AND state='CODE'
        """, id);
  }

  @Override public Optional<String> prove(long id, String codeHash, Instant now) {
    return db.queryForList("""
        UPDATE manager_starts SET state='EMAIL',code_hash=null,code_expires_at=null
        WHERE id=? AND state='CODE' AND code_hash=? AND code_expires_at>? RETURNING email
        """, String.class, id, codeHash, Timestamp.from(now)).stream().findFirst();
  }

  @Override public boolean link(UserId user, String receiver, String phone, Instant now, Instant inbound) {
    return tx.execute(status -> {
      if (db.queryForList("SELECT id FROM users WHERE id=? FOR UPDATE", String.class,
          user.value()).isEmpty()) return false;
      JdbcManagerLinks.lockPhone(db, phone);
      if (unavailable(phone) || !JdbcManagerLinks.firstEligible(db, user)
          || !JdbcManagerLinks.eligible(db, user, receiver)
          || !JdbcManagerLinks.firstLink(db, user, receiver, phone, now, inbound)) return false;
      end(phone);
      return true;
    });
  }

  @Override public void end(String phone) {
    db.update("DELETE FROM manager_starts WHERE phone=?", phone);
  }

  /** The phone of somebody who never answered is not kept. */
  @Scheduled(cron = "0 50 4 * * *")
  public void purge() {
    db.update("DELETE FROM manager_starts WHERE sent_at<now()-interval '7 days'"
        + " OR (state='WAITING' AND created_at<now()-interval '30 days')");
  }
}
