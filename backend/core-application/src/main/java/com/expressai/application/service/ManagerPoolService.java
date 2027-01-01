package com.expressai.application.service;

import com.expressai.application.port.in.ManagerPoolUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ManagerPool;
import com.expressai.application.port.out.ManagerPool.Entry;
import com.expressai.application.port.out.ManagerProvisioning;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.ManagerWelcome;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.id.UserId;
import java.util.HashMap;
import org.springframework.stereotype.Service;

@Service
public class ManagerPoolService implements ManagerPoolUseCase {
  private final ManagerWelcome welcome;
  private final ManagerPool pool;
  private final ManagerProvisioning meta;
  private final ManagerLinkService links;
  private final ManagerNumber settings;
  private final BotRepository bots;

  public ManagerPoolService(ManagerPool pool, ManagerProvisioning meta, ManagerLinkService links,
      ManagerNumber settings, BotRepository bots, ManagerWelcome welcome) {
    this.welcome = welcome;
    this.bots = bots;
    this.pool = pool;
    this.meta = meta;
    this.links = links;
    this.settings = settings;
  }

  @Override public Inventory inventory() {
    var statuses = new HashMap<String, String>();
    var starts = new HashMap<String, String>();
    var numbers = pool.entries().stream().map(n -> {
      if (!statuses.containsKey(n.wabaId())) {
        statuses.put(n.wabaId(), welcome.status(n.wabaId()));
        starts.put(n.wabaId(), welcome.status(n.wabaId(), ManagerWelcome.START));
      }
      return new Entry(n.phoneId(), n.wabaId(), n.digits(), n.capacity(), n.used(),
          statuses.get(n.wabaId()), starts.get(n.wabaId()), n.lastRefusal());
    }).toList();
    return new Inventory(numbers, pool.accounts().stream()
        .filter(a -> a.phoneId() != null || !settings.ownsShared(UserId.of(a.userId()), bots)).toList());
  }

  private static void checkId(String value) {
    if (value == null || !value.matches("[1-9][0-9]{0,30}")) {
      throw new IllegalArgumentException("Invalid Meta ID.");
    }
  }

  /** Moving this account would cut its link and alerts on the settings number. */
  private void checkAccount(UserId user) {
    if (user != null && settings.ownsShared(user, bots)) {
      throw new AssistantConflictException("manager_conflict", "This account uses the settings number.");
    }
  }

  private static void checkCapacity(int capacity) {
    if (capacity < 1) throw new IllegalArgumentException("Invalid capacity.");
  }

  @Override public void add(String wabaId, String phoneId, int capacity, String pin, UserId user) {
    checkId(wabaId);
    checkId(phoneId);
    checkCapacity(capacity);
    checkAccount(user);
    settings.requireAssistantNumber(phoneId, null);
    var phone = meta.inspect(wabaId, phoneId);
    if (phone.onApp()) {
      throw new AssistantConflictException("manager_on_app", "Number is on WhatsApp Business.");
    }
    if (!phone.registered() && (pin == null || !pin.matches("[0-9]{6}"))) {
      throw new AssistantConflictException("manager_pin_required", "Registration needs a new PIN.");
    }
    var line = new ManagerPool.Line(phoneId, phone.digits(), wabaId);
    pool.reserve(line);
    try {
      if (!phone.registered()) meta.register(phoneId, pin);
      meta.subscribe(wabaId);
      pool.publish(line, capacity, user);
    } catch (RuntimeException failure) {
      pool.cancel(phoneId);
      throw failure;
    }
    try {
      welcome.submit(wabaId);
    } catch (AssistantConflictException ignored) {
      // Already published. The operator can retry submission independently.
    }
  }

  @Override public void template(String phoneId) {
    checkId(phoneId);
    String waba = settings.matches(phoneId) ? welcome.settingsWaba() : pool.entries().stream()
        .filter(n -> phoneId.equals(n.phoneId())).map(Entry::wabaId).findFirst().orElse(null);
    welcome.submit(waba);
  }

  @Override public void assign(UserId user, String phoneId) {
    checkAccount(user);
    pool.assign(user, phoneId);
  }

  @Override public void unassign(UserId user, String phoneId) {
    pool.unassign(user, phoneId, () -> links.unlink(user, null)).run();
  }

  @Override public void remove(String phoneId) {
    pool.remove(phoneId);
  }

  @Override public void capacity(String phoneId, int capacity) {
    checkCapacity(capacity);
    pool.capacity(phoneId, capacity);
  }
}
