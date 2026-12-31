package com.expressai.application.port.in;

import com.expressai.application.port.out.ManagerPool.Account;
import com.expressai.application.port.out.ManagerPool.Entry;
import com.expressai.domain.id.UserId;
import java.util.List;

public interface ManagerPoolUseCase {
  record Inventory(List<Entry> numbers, List<Account> accounts) {}

  Inventory inventory();
  /** @param user the account that gets the number, or null for whoever has waited longest */
  void add(String wabaId, String phoneId, int capacity, String pin, UserId user);
  void template(String phoneId);
  void capacity(String phoneId, int capacity);
  void assign(UserId user, String phoneId);
  void unassign(UserId user, String phoneId);
  void remove(String phoneId);
}
