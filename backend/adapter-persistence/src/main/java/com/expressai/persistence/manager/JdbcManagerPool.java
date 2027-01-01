package com.expressai.persistence.manager;

import com.expressai.application.port.out.ManagerPool;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class JdbcManagerPool implements ManagerPool {
  private final JdbcTemplate db;
  private final TransactionTemplate tx;

  public JdbcManagerPool(JdbcTemplate db, PlatformTransactionManager transactions) {
    this.db = db;
    tx = new TransactionTemplate(transactions);
  }

  @Override public Optional<Line> assigned(UserId user) {
    return db.query("""
        SELECT phone_id,digits,waba_id FROM manager_assignments JOIN manager_numbers USING(phone_id)
        WHERE user_id=? AND enabled AND origin='LIST'
        """, (r, i) -> new Line(r.getString(1), r.getString(2), r.getString(3)), user.value())
        .stream().findFirst();
  }

  @Override public Optional<Line> free() {
    return next().flatMap(id -> db.query(
        "SELECT phone_id,digits,waba_id FROM manager_numbers WHERE phone_id=?",
        (r, i) -> new Line(r.getString(1), r.getString(2), r.getString(3)), id).stream().findFirst());
  }

  @Override public boolean configured() {
    return db.queryForObject("SELECT EXISTS(SELECT FROM manager_numbers WHERE origin='LIST' AND enabled)",
        Boolean.class);
  }

  @Override public boolean reserved(String id) {
    return db.queryForObject("""
        SELECT EXISTS(SELECT FROM manager_numbers WHERE origin='LIST' AND enabled AND phone_id=?)
          OR EXISTS(SELECT FROM manager_additions WHERE phone_id=?)
        """, Boolean.class, id, id);
  }

  @Override public List<String> subscriptions() {
    return db.queryForList("""
        SELECT waba_id FROM manager_numbers WHERE origin='LIST' AND enabled
        UNION SELECT waba_id FROM manager_additions
        """, String.class);
  }

  @Override public List<Entry> entries() {
    return db.query("""
        SELECT n.phone_id,waba_id,digits,capacity,
          (SELECT count(*) FROM manager_assignments a WHERE a.phone_id=n.phone_id),r.refusal,r.claimed_at
        FROM manager_numbers n LEFT JOIN LATERAL (
          SELECT refusal,claimed_at FROM manager_invitation_sends s
          WHERE s.phone_id=n.phone_id AND refusal IS NOT NULL AND claimed_at>now()-interval '7 days'
          ORDER BY claimed_at DESC LIMIT 1) r ON true
        WHERE enabled AND origin='LIST' ORDER BY added_order
        """, (r, i) -> new Entry(r.getString(1), r.getString(2), r.getString(3), r.getInt(4),
            r.getInt(5), null, null, r.getString(6) == null ? null
                : new Refusal(r.getString(6), r.getTimestamp(7).toInstant())));
  }

  @Override public List<Account> accounts() {
    return db.query("""
        SELECT u.id,u.email,a.phone_id,w.position IS NOT NULL FROM users u
        LEFT JOIN manager_assignments a ON a.user_id=u.id
        LEFT JOIN manager_waiting w ON w.user_id=u.id ORDER BY w.position,u.email
        """, (r, i) -> new Account(r.getString(1), r.getString(2), r.getString(3), r.getBoolean(4)));
  }

  private static void require(boolean ok) {
    if (!ok) throw new AssistantConflictException("manager_conflict", "Manager number unavailable.");
  }

  @Override public void reserve(Line line) {
    tx.executeWithoutResult(status -> {
      db.execute("SELECT pg_advisory_xact_lock(17432, 1)");
      // Serialize the own-number check with a first link on these digits.
      JdbcManagerLinks.lockPhone(db, line.digits());
      // Left behind when the server stopped while Meta was being asked.
      db.update("DELETE FROM manager_additions WHERE created_at < now() - interval '15 minutes'");
      require(!db.queryForObject("""
          SELECT EXISTS(SELECT FROM bots WHERE btrim(whatsapp_phone_number_id)=? OR
              regexp_replace(whatsapp_number,'[^0-9]','','g')=?)
          OR EXISTS(SELECT FROM manager_numbers WHERE (phone_id=? OR digits=?)
              AND (origin='SETTINGS' OR enabled OR (phone_id=? AND digits<>?)))
          OR EXISTS(SELECT FROM manager_additions WHERE phone_id=? OR digits=?)
          OR EXISTS(SELECT FROM account_manager_links WHERE phone=?)
          """, Boolean.class, line.phoneId(), line.digits(), line.phoneId(), line.digits(),
          line.phoneId(), line.digits(), line.phoneId(), line.digits(), line.digits()));
      db.update("INSERT INTO manager_additions(phone_id,digits,waba_id) VALUES (?,?,?)",
          line.phoneId(), line.digits(), line.wabaId());
    });
  }

  @Override public void cancel(String phoneId) {
    db.update("DELETE FROM manager_additions WHERE phone_id=?", phoneId);
  }

  // One short allocation transaction at a time. Always lock the account before bots,
  // codes and links, in the same order as confirmation and teardown.
  private void allocate(Runnable work) {
    tx.executeWithoutResult(status -> {
      db.execute("SELECT pg_advisory_xact_lock(17432, 2)");
      work.run();
    });
  }

  @Override public void publish(Line line, int capacity, UserId user) {
    allocate(() -> {
      require(db.update("""
          INSERT INTO manager_numbers(phone_id,digits,waba_id,capacity,origin)
          SELECT phone_id,digits,waba_id,?,'LIST' FROM manager_additions
          WHERE phone_id=? AND digits=? AND waba_id=?
          ON CONFLICT(phone_id) DO UPDATE SET enabled=true,capacity=excluded.capacity,
              waba_id=excluded.waba_id,added_order=excluded.added_order
          WHERE manager_numbers.origin='LIST' AND NOT manager_numbers.enabled
          """, capacity, line.phoneId(), line.digits(), line.wabaId()) == 1);
      cancel(line.phoneId());
      if (user != null) {
        lock(user);
        bind(user, line.phoneId());
      }
      fill();
    });
  }

  @Override public void remove(String id) {
    allocate(() -> require(db.update("""
        UPDATE manager_numbers SET enabled=false WHERE phone_id=? AND enabled AND origin='LIST'
          AND NOT EXISTS(SELECT FROM manager_assignments WHERE phone_id=?)
        """, id, id) == 1));
  }

  @Override public void capacity(String id, int capacity) {
    allocate(() -> {
      require(db.update("""
          UPDATE manager_numbers SET capacity=? WHERE phone_id=? AND enabled AND origin='LIST'
            AND ? >= (SELECT count(*) FROM manager_assignments WHERE phone_id=?)
          """, capacity, id, capacity, id) == 1);
      fill();
    });
  }

  private void lock(UserId user) {
    require(!db.queryForList("SELECT id FROM users WHERE id=? FOR UPDATE", String.class,
        user.value()).isEmpty());
    db.queryForList("SELECT id FROM bots WHERE user_id=? ORDER BY id FOR NO KEY UPDATE",
        String.class, user.value());
  }

  @Override public void assign(UserId user, String id) {
    allocate(() -> {
      lock(user);
      bind(user, id);
    });
  }

  private void bind(UserId user, String id) {
    require(db.update("""
        INSERT INTO manager_assignments(user_id, phone_id)
        SELECT ?,phone_id FROM manager_numbers n WHERE enabled AND origin='LIST' AND phone_id=?
          AND capacity > (SELECT count(*) FROM manager_assignments WHERE phone_id=n.phone_id)
        ON CONFLICT DO NOTHING
        """, user.value(), id) == 1);
    db.update("DELETE FROM manager_waiting WHERE user_id=?", user.value());
    db.update("DELETE FROM account_manager_codes WHERE user_id=?", user.value());
  }

  @Override public Runnable unassign(UserId user, String id, Supplier<Runnable> unlink) {
    return tx.execute(status -> {
      db.execute("SELECT pg_advisory_xact_lock(17432, 2)");
      lock(user);
      require(db.update("DELETE FROM manager_assignments WHERE user_id=? AND phone_id=?",
          user.value(), id) == 1);
      var notify = unlink.get();
      fill();
      return notify;
    });
  }

  private Optional<String> next() {
    return db.queryForList("""
        SELECT phone_id FROM manager_numbers n WHERE enabled AND origin='LIST'
        AND capacity > (SELECT count(*) FROM manager_assignments WHERE phone_id=n.phone_id)
        ORDER BY added_order LIMIT 1
        """, String.class).stream().findFirst();
  }

  private void fill() {
    for (String id : db.queryForList("SELECT user_id FROM manager_waiting ORDER BY position",
        String.class)) {
      var line = next();
      if (line.isEmpty()) break;
      var user = UserId.of(id);
      lock(user);
      bind(user, line.get());
    }
  }

  @Override public boolean request(UserId user) {
    return tx.execute(status -> {
      db.execute("SELECT pg_advisory_xact_lock(17432, 2)");
      lock(user);
      if (assigned(user).isPresent()) return false;
      var line = next();
      if (line.isPresent()) {
        bind(user, line.get());
        return false;
      }
      return db.update("""
          INSERT INTO manager_waiting(user_id,notified) VALUES (?,true)
          ON CONFLICT(user_id) DO UPDATE SET notified=true WHERE NOT manager_waiting.notified
          """, user.value()) == 1;
    });
  }

  @Override public void retryNotice(UserId user) {
    db.update("UPDATE manager_waiting SET notified=false WHERE user_id=?", user.value());
  }
}
