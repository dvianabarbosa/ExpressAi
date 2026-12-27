package com.expressai.persistence.manager;

import com.expressai.application.port.out.ManagerLinks;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class JdbcManagerLinks implements ManagerLinks {
  private final JdbcTemplate db;
  private final TransactionTemplate tx;

  public JdbcManagerLinks(JdbcTemplate db, PlatformTransactionManager transactions) {
    this.db = db;
    this.tx = new TransactionTemplate(transactions);
  }

  @Override public Optional<Link> byUser(UserId id) {
    return find("user_id = ?", id.value());
  }

  @Override public Optional<Link> byPhone(String phone) {
    return find("phone = ?", phone);
  }

  private Optional<Link> find(String predicate, String key) {
    return db.query("SELECT * FROM account_manager_links WHERE " + predicate, (r, i) ->
        new Link(UserId.of(r.getString("user_id")), r.getString("phone"),
            r.getTimestamp("verified_at").toInstant(), r.getTimestamp("last_inbound_at").toInstant(),
            Optional.ofNullable(r.getString("active_bot_id")).map(BotId::of).orElse(null)), key)
        .stream().findFirst();
  }

  @Override public void mint(UserId id, String hash, Instant expires) {
    db.update("""
        INSERT INTO account_manager_codes (user_id, code_hash, expires_at) VALUES (?, ?, ?)
        ON CONFLICT (user_id) DO UPDATE SET code_hash = excluded.code_hash,
          expires_at = excluded.expires_at, phone = null, token_hash = null, sent_at = null
        """, id.value(), hash, Timestamp.from(expires));
  }

  @Override public boolean stage(String hash, String phone, String tokenHash, Instant now,
      Consumer<UserId> mail) {
    // The row lock serializes two senders. A mail exception rolls back consumption.
    return tx.execute(status -> {
      var claimed = db.query("""
          UPDATE account_manager_codes SET code_hash = null, phone = ?, token_hash = ?,
            sent_at = ?, expires_at = ?
          WHERE code_hash = ? AND expires_at > ?
            AND NOT EXISTS (SELECT 1 FROM account_manager_links WHERE phone = ?)
          RETURNING user_id
          """, (r, i) -> UserId.of(r.getString(1)), phone, tokenHash, Timestamp.from(now),
          Timestamp.from(now.plusSeconds(900)), hash, Timestamp.from(now), phone);
      claimed.forEach(mail);
      return !claimed.isEmpty();
    });
  }

  @Override public Optional<Pending> pending(String tokenHash, Instant now) {
    return db.query("""
        SELECT user_id, phone FROM account_manager_codes WHERE token_hash = ? AND expires_at > ?
        """, (r, i) -> new Pending(UserId.of(r.getString(1)), r.getString(2)),
        tokenHash, Timestamp.from(now)).stream().findFirst();
  }

  @Override public boolean confirm(String tokenHash, Instant now,
      BiConsumer<Pending, Optional<Link>> teardown) {
    try {
      return tx.execute(status -> {
        var pending = pending(tokenHash, now);
        if (pending.isEmpty()) return false;
        Pending next = pending.get();
        lockAccount(next.userId());
        var claimed = db.query("""
            DELETE FROM account_manager_codes WHERE token_hash = ? AND expires_at > ?
            RETURNING sent_at
            """, (r, i) -> r.getTimestamp(1), tokenHash, Timestamp.from(now));
        if (claimed.isEmpty()) return false;
        var old = byUser(next.userId());
        if (byPhone(next.phone()).filter(l -> !l.userId().equals(next.userId())).isPresent()) {
          return false;
        }
        db.update("""
            INSERT INTO account_manager_links (user_id, phone, verified_at, last_inbound_at)
            VALUES (?, ?, ?, ?) ON CONFLICT (user_id) DO UPDATE SET phone = excluded.phone,
              verified_at = excluded.verified_at, last_inbound_at = excluded.last_inbound_at,
              active_bot_id = null, held_text = null, held_at = null
            """, next.userId().value(), next.phone(), Timestamp.from(now), claimed.get(0));
        teardown.accept(next, old);
        return true;
      });
    } catch (DuplicateKeyException conflict) {
      // Another account won the unique phone between the check and the insert.
      return false;
    }
  }

  private void lockAccount(UserId id) {
    db.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", String.class, id.value());
  }

  @Override public Optional<Link> unlink(UserId id, Link expected, Consumer<Link> teardown) {
    return tx.execute(status -> {
      lockAccount(id);
      Optional<Link> old = byUser(id);
      if (expected != null && old.filter(l -> l.phone().equals(expected.phone())
          && l.verifiedAt().equals(expected.verifiedAt())).isEmpty()) return Optional.empty();
      db.update("DELETE FROM account_manager_codes WHERE user_id = ?", id.value());
      db.update("DELETE FROM account_manager_links WHERE user_id = ?", id.value());
      old.ifPresent(teardown);
      return old;
    });
  }

  @Override public boolean touch(Link link, Instant at) {
    return db.update("""
        UPDATE account_manager_links SET last_inbound_at = greatest(last_inbound_at, ?)
        WHERE user_id = ? AND phone = ? AND verified_at = ?
        """, Timestamp.from(at), link.userId().value(), link.phone(),
        Timestamp.from(link.verifiedAt())) == 1;
  }

  @Override public boolean hold(Link link, String text, Instant at) {
    return db.update("""
        UPDATE account_manager_links SET held_text = ?, held_at = ?
        WHERE user_id = ? AND phone = ? AND verified_at = ?
          AND active_bot_id IS NOT DISTINCT FROM ?
        """, text, Timestamp.from(at), link.userId().value(), link.phone(),
        Timestamp.from(link.verifiedAt()), link.active() == null ? null : link.active().value()) == 1;
  }

  @Override public Optional<Choice> choose(Link link, BotId bot, Instant now) {
    // Lock before reading held_text so a second tap observes the first tap's clear.
    return db.query("""
        WITH previous AS (
          SELECT user_id, held_text, held_at FROM account_manager_links
          WHERE user_id = ? AND phone = ? AND verified_at = ? FOR UPDATE
        )
        UPDATE account_manager_links l SET active_bot_id = ?, held_text = null, held_at = null
        FROM previous p WHERE l.user_id = p.user_id
          AND EXISTS (SELECT 1 FROM bots b WHERE b.user_id = p.user_id AND b.id = ?)
        RETURNING CASE WHEN p.held_at > ? THEN p.held_text END
        """, (r, i) -> new Choice(r.getString(1)), link.userId().value(), link.phone(),
        Timestamp.from(link.verifiedAt()), bot.value(), bot.value(),
        Timestamp.from(now.minusSeconds(600))).stream().findFirst();
  }

  @Override public boolean active(String hash, Instant now) {
    return db.queryForObject("SELECT EXISTS(SELECT 1 FROM account_manager_codes"
        + " WHERE code_hash = ? AND expires_at > ?)", Boolean.class, hash, Timestamp.from(now));
  }
}
