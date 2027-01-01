package com.expressai.persistence.manager;

import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.service.support.LinkTokens;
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
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class JdbcManagerLinks implements ManagerLinks {
  private final JdbcTemplate db;
  private final TransactionTemplate tx;

  private final String phoneId;
  private final String digits;

  public JdbcManagerLinks(JdbcTemplate db, PlatformTransactionManager transactions,
      @org.springframework.beans.factory.annotation.Value("${expressai.manager.phone-number-id:}") String phoneId,
      @org.springframework.beans.factory.annotation.Value("${expressai.manager.number:}") String digits) {
    this.phoneId = phoneId.strip();
    this.digits = digits.strip();
    this.db = db;
    this.tx = new TransactionTemplate(transactions);
  }

  @Override public ManagerLinks on(String id) {
    return phoneId.equals(id) ? this : new JdbcManagerLinks(db, tx.getTransactionManager(), id, "");
  }

  @Override public boolean managerDigits(String phone) {
    return db.queryForObject("""
        SELECT EXISTS(SELECT FROM manager_numbers WHERE digits=?)
          OR EXISTS(SELECT FROM manager_additions WHERE digits=?)
        """, Boolean.class, phone, phone);
  }

  @org.springframework.context.event.EventListener(org.springframework.context.event.ContextRefreshedEvent.class)
  public void registerNumber() {
    if (phoneId.isEmpty() || digits.isEmpty()) return;
    tx.executeWithoutResult(status -> {
      db.execute("SELECT pg_advisory_xact_lock(17432, 1)");
      lockPhone(db, digits);
      if (db.queryForObject("""
          SELECT EXISTS(SELECT FROM manager_numbers WHERE origin='LIST' AND enabled AND (phone_id=? OR digits=?))
            OR EXISTS(SELECT FROM manager_additions WHERE (phone_id=? OR digits=?)
              AND created_at > now() - interval '15 minutes')
          """, Boolean.class, phoneId, digits, phoneId, digits)) {
        throw new IllegalStateException("Manager settings conflict with the number pool");
      }
      db.update("""
          INSERT INTO manager_numbers(phone_id, digits) VALUES (?, ?)
          ON CONFLICT (phone_id) DO UPDATE SET digits = excluded.digits,
            origin = 'SETTINGS', enabled = true
          """, phoneId, digits);
      // The same number registered again gets a new Meta id. Links and their protection follow the
      // number: left on the old id, private messages would reach the assistant that shares it.
      String former = " WHERE phone_id IN (SELECT phone_id FROM manager_numbers"
          + " WHERE origin='SETTINGS' AND digits = ? AND phone_id <> ?)";
      for (String table : new String[] {
          "account_manager_links", "account_manager_codes", "manager_link_intervals"}) {
        db.update("UPDATE " + table + " SET phone_id = ?" + former, phoneId, digits, phoneId);
      }
      db.update("UPDATE manager_routes r SET phone_id = ?" + former + " AND NOT EXISTS (SELECT 1"
          + " FROM manager_routes n WHERE n.phone_id = ? AND n.message_hash = r.message_hash)",
          phoneId, digits, phoneId, phoneId);
    });
  }

  @Override public void retainWaba(String wabaId) {
    if (wabaId == null || wabaId.isBlank()) return;
    db.update("UPDATE manager_numbers SET waba_id=? WHERE origin='SETTINGS' AND phone_id=? AND waba_id IS DISTINCT FROM ?",
        wabaId, phoneId, wabaId);
  }

  @Override public Optional<String> managerWaba() {
    return db.queryForList("SELECT waba_id FROM manager_numbers WHERE phone_id=? AND waba_id IS NOT NULL",
        String.class, phoneId).stream().findFirst();
  }

  @Override public Optional<Link> byUser(UserId id) {
    return find("user_id = ? AND phone_id = ?", id.value(), phoneId);
  }

  @Override public Optional<Link> byPhone(String phone) {
    return find("phone = ? AND phone_id = ?", phone, phoneId);
  }

  private Optional<Link> find(String predicate, String... keys) {
    return db.query("SELECT * FROM account_manager_links WHERE " + predicate, (r, i) ->
        new Link(UserId.of(r.getString("user_id")), r.getString("phone"),
            r.getTimestamp("verified_at").toInstant(), r.getTimestamp("last_inbound_at").toInstant(),
            Optional.ofNullable(r.getString("active_bot_id")).map(BotId::of).orElse(null),
            r.getString("phone_id")), (Object[]) keys)
        .stream().findFirst();
  }

  @Override public void mint(UserId id, String hash, Instant expires) {
    tx.executeWithoutResult(status -> {
      lockAccount(id);
      if (!eligible(id)) {
        throw new com.expressai.domain.exception.AssistantConflictException(
            "manager_unavailable", "Manager number unavailable.");
      }
      code(db, id, phoneId, hash, expires);
    });
  }

  /** Caller holds the user lock and has checked eligibility. Replaces any code of the account. */
  static void code(JdbcTemplate db, UserId id, String phoneId, String hash, Instant expires) {
    db.update("""
        INSERT INTO account_manager_codes (user_id, code_hash, expires_at, phone_id) VALUES (?, ?, ?, ?)
        ON CONFLICT (user_id) DO UPDATE SET phone_id = excluded.phone_id, code_hash = excluded.code_hash,
          expires_at = excluded.expires_at, phone = null, token_hash = null, sent_at = null
        """, id.value(), hash, Timestamp.from(expires), phoneId);
  }

  private boolean eligible(UserId id) {
    return eligible(db, id, phoneId);
  }

  static boolean eligible(JdbcTemplate db, UserId id, String phoneId) {
    return db.queryForObject("""
        SELECT NOT EXISTS(SELECT FROM manager_assignments WHERE user_id=? AND phone_id<>?)
          AND (NOT EXISTS(SELECT FROM manager_numbers WHERE phone_id=? AND origin='LIST')
            OR EXISTS(SELECT FROM manager_assignments WHERE user_id=? AND phone_id=?))
        """, Boolean.class, id.value(), phoneId, phoneId, id.value(), phoneId);
  }

  @Override public boolean firstEligible(UserId user) {
    return firstEligible(db, user);
  }

  static boolean firstEligible(JdbcTemplate db, UserId user) {
    return db.queryForObject("""
        SELECT NOT EXISTS(SELECT FROM account_manager_links WHERE user_id=?)
           AND NOT EXISTS(SELECT FROM bots WHERE user_id=?)
        """, Boolean.class, user.value(), user.value());
  }

  static void lockPhone(JdbcTemplate db, String phone) {
    db.queryForList("SELECT pg_advisory_xact_lock(17433, hashtext(?))", LinkTokens.sha256Hex(phone));
  }

  /** Caller holds the user and phone locks and has checked first-link eligibility. */
  static boolean firstLink(JdbcTemplate db, UserId user, String phoneId, String phone,
      Instant now, Instant inbound) {
    if (db.update("""
        INSERT INTO account_manager_links(user_id, phone, phone_id, verified_at, last_inbound_at, setup_name)
        VALUES (?,?,?,?,?,'') ON CONFLICT DO NOTHING
        """, user.value(), phone, phoneId, Timestamp.from(now), Timestamp.from(inbound)) != 1) {
      return false;
    }
    db.update("DELETE FROM account_manager_codes WHERE user_id=?", user.value());
    db.update("DELETE FROM manager_invitations WHERE user_id=?", user.value());
    return true;
  }

  @Override public Optional<UserId> firstCode(String hash, String phone, Instant now, Instant inbound,
      java.util.function.Predicate<UserId> serves) {
    return tx.execute(status -> {
      var candidate = db.queryForList("""
          SELECT user_id FROM account_manager_codes WHERE code_hash=? AND phone_id=? AND expires_at>?
          """, String.class, hash, phoneId, Timestamp.from(now)).stream().findFirst().map(UserId::of);
      if (candidate.isEmpty()) return Optional.empty();
      UserId user = candidate.get();
      lockAccount(user);
      lockPhone(db, phone);
      if (!firstEligible(user) || !eligible(user) || managerDigits(phone) || !serves.test(user)
          || db.queryForList("""
              SELECT user_id FROM account_manager_codes WHERE user_id=? AND code_hash=?
                AND phone_id=? AND expires_at>? FOR UPDATE
              """, String.class, user.value(), hash, phoneId, Timestamp.from(now)).isEmpty()) {
        return Optional.empty();
      }
      return firstLink(db, user, phoneId, phone, now, inbound) ? candidate : Optional.empty();
    });
  }

  @Override public boolean stage(String hash, String phone, String tokenHash, Instant now,
      Instant inbound, Consumer<UserId> mail) {
    // Reserve by token before leaving the transaction. Only that token can undo a failed send.
    record Claim(UserId user, Timestamp expires) {}
    var claimed = tx.execute(status -> db.query("""
        WITH previous AS (
          SELECT user_id, expires_at FROM account_manager_codes
          WHERE code_hash = ? AND expires_at > ? AND phone_id = ? FOR UPDATE
        )
        UPDATE account_manager_codes c SET code_hash = null, phone = ?, token_hash = ?,
          sent_at = ?, expires_at = ?
        FROM previous p WHERE c.user_id = p.user_id
          AND NOT EXISTS (SELECT 1 FROM account_manager_links l WHERE l.phone = ?
              AND (l.user_id <> c.user_id OR l.phone_id = c.phone_id))
        RETURNING c.user_id, p.expires_at
        """, (r, i) -> new Claim(UserId.of(r.getString(1)), r.getTimestamp(2)),
        hash, Timestamp.from(now), phoneId, phone, tokenHash, Timestamp.from(inbound),
        Timestamp.from(now.plusSeconds(900)), phone));
    if (claimed.isEmpty()) return false;
    Claim claim = claimed.get(0);
    try {
      mail.accept(claim.user());
      return true;
    } catch (RuntimeException failure) {
      db.update("""
          UPDATE account_manager_codes SET code_hash=?, expires_at=?, phone=null,
            token_hash=null, sent_at=null WHERE user_id=? AND token_hash=? AND phone_id=?
          """, hash, claim.expires(), claim.user().value(), tokenHash, phoneId);
      throw failure;
    }
  }

  @Override public Optional<Pending> pending(String tokenHash, Instant now) {
    return db.query("""
        SELECT user_id, phone, phone_id FROM account_manager_codes WHERE token_hash = ? AND expires_at > ?
        """, (r, i) -> new Pending(UserId.of(r.getString(1)), r.getString(2), r.getString(3)),
        tokenHash, Timestamp.from(now)).stream().findFirst();
  }

  @Override public boolean confirm(String tokenHash, Instant now,
      BiConsumer<Pending, Optional<Link>> teardown) {
    try {
      return tx.execute(status -> {
        var pending = pending(tokenHash, now);
        if (pending.isEmpty()) return false;
        Pending next = pending.get();
        if (!phoneId.equals(next.phoneId())) return false;
        lockAccount(next.userId());
        lockPhone(db, next.phone());
        if (!eligible(next.userId()) || managerDigits(next.phone())) return false;
        var claimed = db.query("""
            DELETE FROM account_manager_codes WHERE token_hash = ? AND expires_at > ? AND phone_id = ?
            RETURNING sent_at
            """, (r, i) -> r.getTimestamp(1), tokenHash, Timestamp.from(now), phoneId);
        if (claimed.isEmpty()) return false;
        lockBots(next.userId());
        var old = find("user_id = ?", next.userId().value());
        if (find("phone = ?", next.phone()).filter(l -> !l.userId().equals(next.userId())).isPresent()) {
          return false;
        }
        db.update("""
            INSERT INTO account_manager_links (user_id, phone, verified_at, last_inbound_at, phone_id)
            VALUES (?, ?, ?, ?, ?) ON CONFLICT (user_id) DO UPDATE SET phone = excluded.phone,
              phone_id = excluded.phone_id,
              verified_at = excluded.verified_at, last_inbound_at = excluded.last_inbound_at,
              active_bot_id = null, held_text = null, held_at = null,
              setup_name = null, setup_number = null, setup_language = 'es'
            """, next.userId().value(), next.phone(), Timestamp.from(now), claimed.get(0), phoneId);
        db.update("""
            UPDATE account_manager_links SET setup_name='' WHERE user_id=?
            AND NOT EXISTS(SELECT FROM bots WHERE user_id=?)
            """, next.userId().value(), next.userId().value());
        db.update("DELETE FROM manager_invitations WHERE user_id=?", next.userId().value());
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
      lockBots(id);
      Optional<Link> old = expected == null ? find("user_id = ?", id.value()) : byUser(id);
      if (expected != null && old.filter(l -> l.phone().equals(expected.phone())
          && l.verifiedAt().equals(expected.verifiedAt())).isEmpty()) return Optional.empty();
      if (expected == null) {
        db.update("DELETE FROM account_manager_codes WHERE user_id = ?", id.value());
      } else {
        db.update("DELETE FROM account_manager_codes WHERE user_id=? AND phone_id=?", id.value(), phoneId);
      }
      db.update("DELETE FROM manager_invitations WHERE user_id=?", id.value());
      db.update("DELETE FROM account_manager_links WHERE user_id = ?", id.value());
      old.ifPresent(teardown);
      return old;
    });
  }

  @Override public Setup setup(Link link) {
    return db.queryForObject("""
        SELECT setup_name, setup_number, setup_language FROM account_manager_links
        WHERE user_id=? AND phone_id=? AND phone=? AND verified_at=?
        """, (r, i) -> new Setup(r.getString(1), r.getString(2), r.getString(3)), link.userId().value(),
        phoneId, link.phone(), Timestamp.from(link.verifiedAt()));
  }

  @Override public void setup(Link link, Setup answers) {
    if (db.update("""
        UPDATE account_manager_links SET setup_name=?, setup_number=?, setup_language=?
        WHERE user_id=? AND phone_id=? AND phone=? AND verified_at=?
        """, answers.name(), answers.number(), answers.language(), link.userId().value(), phoneId, link.phone(),
        Timestamp.from(link.verifiedAt())) != 1) throw new IllegalStateException("Manager link changed");
  }

  @Override public boolean touch(Link link, Instant at) {
    return db.update("""
        UPDATE account_manager_links SET last_inbound_at = greatest(last_inbound_at, ?)
        WHERE user_id = ? AND phone = ? AND verified_at = ? AND phone_id = ?
        """, Timestamp.from(at), link.userId().value(), link.phone(),
        Timestamp.from(link.verifiedAt()), phoneId) == 1;
  }

  @Override public boolean hold(Link link, String text, Instant at) {
    var cutoff = Timestamp.from(at.minusSeconds(600));
    return db.update("""
        UPDATE account_manager_links SET held_text = concat_ws(chr(10),
          CASE WHEN held_at > ? THEN held_text END, cast(? as text)),
          held_at = CASE WHEN held_at > ? THEN held_at ELSE ? END
        WHERE user_id = ? AND phone = ? AND verified_at = ? AND phone_id = ?
          AND active_bot_id IS NOT DISTINCT FROM ?
          AND length(concat_ws(chr(10), CASE WHEN held_at > ? THEN held_text END,
              cast(? as text))) <= 4096
        """, cutoff, text, cutoff, Timestamp.from(at), link.userId().value(), link.phone(),
        Timestamp.from(link.verifiedAt()), phoneId, link.active() == null ? null : link.active().value(),
        cutoff, text) == 1;
  }

  @Override public Optional<Choice> choose(Link link, BotId bot, Instant now) {
    // Lock before reading held_text so a second tap observes the first tap's clear.
    return db.query("""
        WITH previous AS (
          SELECT user_id, held_text, held_at FROM account_manager_links
          WHERE user_id = ? AND phone = ? AND verified_at = ? AND phone_id = ? FOR UPDATE
        )
        UPDATE account_manager_links l SET active_bot_id = ?, held_text = null, held_at = null
        FROM previous p WHERE l.user_id = p.user_id
          AND EXISTS (SELECT 1 FROM bots b WHERE b.user_id = p.user_id AND b.id = ?)
        RETURNING CASE WHEN p.held_at > ? THEN p.held_text END
        """, (r, i) -> new Choice(r.getString(1)), link.userId().value(), link.phone(),
        Timestamp.from(link.verifiedAt()), phoneId, bot.value(), bot.value(),
        Timestamp.from(now.minusSeconds(600))).stream().findFirst();
  }

  @Override public boolean active(String hash, Instant now) {
    return db.queryForObject("SELECT EXISTS(SELECT 1 FROM account_manager_codes"
        + " WHERE code_hash = ? AND expires_at > ? AND phone_id = ?)",
        Boolean.class, hash, Timestamp.from(now), phoneId);
  }

  // Deletion locks the bot before cascading to links and conversations.
  private void lockBots(UserId user) {
    db.queryForList("SELECT id FROM bots WHERE user_id = ? ORDER BY id FOR NO KEY UPDATE",
        String.class, user.value());
  }

  /** Longer than any history Meta can replay, and no longer: these rows survive the account. */
  @Scheduled(cron = "0 40 4 * * *")
  public void purge() {
    db.update("DELETE FROM manager_link_intervals WHERE ended_at < now() - interval '1 year'");
    db.update("DELETE FROM manager_routes WHERE created_at < now() - interval '1 year'");
  }

  private static String generation(Link link) {
    return LinkTokens.sha256Hex(link.userId().value() + ":" + link.phone() + ":" + link.verifiedAt());
  }

  @Override public void observe(String hash, Link current) {
    observe(phoneId, hash, current);
  }

  private void observe(String id, String hash, Link current) {
    // A copy in history protects the id without claiming live work.
    db.update("""
        INSERT INTO manager_routes(phone_id, message_hash, generation, completed)
        VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
        """, id, hash, current == null ? null : generation(current), current == null);
  }

  @Override public void remember(String hash, Link link) {
    if (link == null) {
      observe(hash, null);
      return;
    }
    // Snapshot the destination on the first live delivery, including a sole assistant.
    db.update("""
        INSERT INTO manager_routes(phone_id, message_hash, generation, completed, bot_id, previous_inbound)
        SELECT phone_id, ?, ?, false, coalesce(active_bot_id,
            (SELECT min(id) FROM bots WHERE user_id = l.user_id HAVING count(*) = 1)),
            last_inbound_at FROM account_manager_links l
        WHERE phone_id = ? AND user_id = ? AND phone = ? AND verified_at = ?
        ON CONFLICT (phone_id, message_hash) DO UPDATE SET
          retried = manager_routes.previous_inbound IS NOT NULL,
          bot_id = CASE WHEN manager_routes.previous_inbound IS NULL
              THEN excluded.bot_id ELSE manager_routes.bot_id END,
          previous_inbound = coalesce(manager_routes.previous_inbound, excluded.previous_inbound)
        WHERE manager_routes.generation = excluded.generation AND NOT manager_routes.completed
        """, hash, generation(link), phoneId, link.userId().value(), link.phone(),
        Timestamp.from(link.verifiedAt()));
  }

  @Override public boolean routed(String hash) {
    return routed(phoneId, hash);
  }

  private boolean routed(String id, String hash) {
    return db.queryForObject("SELECT EXISTS(SELECT 1 FROM manager_routes WHERE phone_id=? AND message_hash=?)",
        Boolean.class, id, hash);
  }

  @Override public boolean protectedEvent(String id, String phone, String hash, Instant at) {
    // With no manager history, a single registry lookup rules out both directions.
    var numbers = db.queryForList("""
        SELECT digits FROM manager_numbers WHERE phone_id=? OR digits=?
        UNION SELECT digits FROM manager_additions WHERE digits=?
        """, String.class, id, phone, phone);
    if (numbers.isEmpty()) return false;
    if (numbers.contains(phone) || (hash != null && routed(id, hash))) return true;
    Link current = find("phone_id = ? AND phone = ?", id, phone).orElse(null);
    if (current == null && !past(id, phone, at)) {
      for (String alias : db.queryForList("""
          SELECT phone_id FROM manager_numbers WHERE phone_id<>? AND digits=
            (SELECT digits FROM manager_numbers WHERE phone_id=?)
          """, String.class, id, id)) {
        if ((hash != null && routed(alias, hash)) || past(alias, phone, at)
            || find("phone_id=? AND phone=?", alias, phone).isPresent()) return true;
      }
      return false;
    }
    if (hash != null) observe(id, hash, current);
    return true;
  }

  @Override public boolean past(String phone, Instant at) {
    return past(phoneId, phone, at);
  }

  private boolean past(String id, String phone, Instant at) {
    if (at == null) {
      return db.queryForObject("SELECT EXISTS(SELECT 1 FROM manager_link_intervals WHERE phone_id=? AND phone=?)",
          Boolean.class, id, phone);
    }
    // Meta timestamps have one-second precision. Protect both boundary seconds.
    return db.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM manager_link_intervals WHERE phone_id=? AND phone = ?
          AND verified_at < ? AND ended_at >= ?)
        """, Boolean.class, id, phone, Timestamp.from(at.plusSeconds(1)), Timestamp.from(at));
  }

  @Override public void process(String hash, Link link, Runnable prepare, Runnable flush,
      Consumer<Link> work) {
    boolean pending = tx.execute(status -> {
      var rows = db.queryForList("""
          SELECT prepared, flushed FROM manager_routes WHERE phone_id=? AND message_hash=?
            AND generation=? AND NOT completed FOR UPDATE
          """, phoneId, hash, generation(link));
      if (rows.isEmpty()) return false;
      if (!Boolean.TRUE.equals(rows.get(0).get("prepared"))) {
        if (!lockCurrent(link)) return false;
        prepare.run();
        db.update("UPDATE manager_routes SET prepared=true WHERE phone_id=? AND message_hash=?",
            phoneId, hash);
      }
      return !Boolean.TRUE.equals(rows.get(0).get("flushed"));
    });
    if (pending) {
      // Individual notifications have their own claims. A crash here can safely resume the scan.
      flush.run();
      db.update("UPDATE manager_routes SET flushed=true WHERE phone_id=? AND message_hash=?",
          phoneId, hash);
    }
    tx.executeWithoutResult(status -> {
      var claimed = db.query("""
          SELECT bot_id, previous_inbound FROM manager_routes WHERE phone_id=? AND message_hash=?
            AND generation=? AND prepared AND flushed AND NOT completed FOR UPDATE
          """, (r, i) -> new Link(link.userId(), link.phone(), link.verifiedAt(),
              r.getTimestamp(2).toInstant(), Optional.ofNullable(r.getString(1)).map(BotId::of).orElse(null), phoneId),
          phoneId, hash, generation(link));
      if (!claimed.isEmpty() && lockCurrent(link)) work.accept(claimed.get(0));
    });
  }

  private boolean lockCurrent(Link link) {
    lockAccount(link.userId());
    lockBots(link.userId());
    return eligible(link.userId()) && byUser(link.userId()).filter(l -> link.phone().equals(l.phone())
        && link.verifiedAt().equals(l.verifiedAt())).isPresent();
  }

  @Override public boolean complete(String hash, Link link) {
    return db.update("""
        UPDATE manager_routes SET completed=true WHERE phone_id=? AND message_hash=?
          AND generation=? AND prepared AND NOT completed
        """, phoneId, hash, generation(link)) == 1;
  }

  @Override public void defer(String hash, String effect) {
    db.update("UPDATE manager_routes SET effect=? WHERE phone_id=? AND message_hash=?",
        effect, phoneId, hash);
  }

  @Override public Optional<String> deferred(String hash) {
    return db.queryForList("SELECT effect FROM manager_routes WHERE phone_id=? AND message_hash=? AND effect IS NOT NULL",
        String.class, phoneId, hash).stream().findFirst();
  }

  @Override public boolean retried(String hash) {
    return db.queryForObject("SELECT retried FROM manager_routes WHERE phone_id=? AND message_hash=?",
        Boolean.class, phoneId, hash);
  }

  @Override public <T> T withBotLock(BotId bot, java.util.function.Supplier<T> action) {
    return tx.execute(status -> {
      db.queryForObject("SELECT id FROM bots WHERE id = ? FOR NO KEY UPDATE", String.class,
          bot.value());
      return action.get();
    });
  }

  @Override public boolean admitEmployee(BotId bot, String sender, String phone, Instant verifiedAt) {
    return tx.execute(status -> !db.queryForList("""
        SELECT id FROM bots WHERE id=? AND whatsapp_phone_number_id=? AND admin_phone=?
          AND admin_phone_verified_at=? FOR NO KEY UPDATE
        """, String.class, bot.value(), sender, phone, Timestamp.from(verifiedAt)).isEmpty());
  }
}
