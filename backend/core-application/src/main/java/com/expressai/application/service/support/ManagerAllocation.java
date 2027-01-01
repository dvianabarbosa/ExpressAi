package com.expressai.application.service.support;

import com.expressai.application.port.out.AccountSecurityNotifier;
import com.expressai.application.port.out.ManagerPool;
import com.expressai.domain.id.UserId;
import java.util.Arrays;
import java.util.logging.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ManagerAllocation {
  private static final Logger log = Logger.getLogger(ManagerAllocation.class.getName());
  final ManagerPool pool;
  private final AccountSecurityNotifier mail;
  private final String operator;
  private final String base;

  public ManagerAllocation(ManagerPool pool, AccountSecurityNotifier mail,
      @Value("${expressai.admin.emails:}") String admins,
      @Value("${expressai.app.base-url}") String base) {
    this.base = base.replaceFirst("/+$", "");
    this.pool = pool;
    this.mail = mail;
    this.operator = Arrays.stream(admins.split(",")).map(String::strip)
        .filter(s -> !s.isEmpty()).findFirst().orElse("");
  }

  /** A visitor typed their phone and no number can write to them yet. */
  public void visitorWaiting() {
    try {
      if (!operator.isEmpty() && mail.available()) {
        mail.send(operator, "Manager number needed",
            "A visitor of the website is waiting for a manager number.\n" + base + "/dashboard/admin/manager-numbers");
      }
    } catch (RuntimeException unavailable) {
      log.warning("[manager-pool] notice failed cause=" + unavailable.getClass().getSimpleName());
    }
  }

  void request(UserId user) {
    try {
      if (!pool.request(user)) return;
    } catch (RuntimeException failure) {
      // The next visit asks again: neither the assistant just created nor the page depends on it.
      log.warning("[manager-pool] request failed cause=" + failure.getClass().getSimpleName());
      return;
    }
    try {
      if (!operator.isEmpty() && mail.available()) {
        mail.send(operator, "Manager number needed",
            "An account is waiting for a manager number.\n" + base + "/dashboard/admin/manager-numbers");
        return;
      }
    } catch (RuntimeException unavailable) {
      // Retry on a subsequent visit. Never expose a mail provider response.
    }
    pool.retryNotice(user);
  }
}
