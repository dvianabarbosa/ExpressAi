package com.expressai.web.admin;

import com.expressai.application.port.in.ManagerPoolUseCase;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.AuthenticatedUser;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/manager-numbers")
public class AdminManagerNumbersController {
  private final ManagerPoolUseCase pool;
  private final Set<String> operators;

  public AdminManagerNumbersController(ManagerPoolUseCase pool,
      @Value("${expressai.admin.emails:}") String emails) {
    this.pool = pool;
    this.operators = Arrays.stream(emails.split(",")).map(s -> s.strip().toLowerCase(Locale.ROOT))
        .filter(s -> !s.isEmpty()).collect(Collectors.toUnmodifiableSet());
  }

  private void authorize(AuthenticatedUser user) {
    if (user == null || !operators.contains(user.email().toLowerCase(Locale.ROOT))) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
  }

  @GetMapping
  public ManagerPoolUseCase.Inventory inventory(@AuthenticationPrincipal AuthenticatedUser user) {
    authorize(user);
    return pool.inventory();
  }

  record Change(String action, String phoneId, String wabaId, String userId,
      Integer capacity, String pin) {
    @Override public String toString() { return "Manager number change"; }
  }

  @PostMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void change(@AuthenticationPrincipal AuthenticatedUser user, @RequestBody Change change) {
    authorize(user);
    if (change.phoneId() == null || change.action() == null) throw invalid();
    switch (change.action()) {
      case "add" -> pool.add(change.wabaId(), change.phoneId(),
          change.capacity() == null ? 1 : change.capacity(), change.pin(),
          change.userId() == null || change.userId().isBlank() ? null : UserId.of(change.userId()));
      case "capacity" -> {
        if (change.capacity() == null) throw invalid();
        pool.capacity(change.phoneId(), change.capacity());
      }
      case "assign", "unassign" -> {
        if (change.userId() == null || change.userId().isBlank()) throw invalid();
        var account = UserId.of(change.userId());
        if ("assign".equals(change.action())) pool.assign(account, change.phoneId());
        else pool.unassign(account, change.phoneId());
      }
      case "template" -> pool.template(change.phoneId());
      case "remove" -> pool.remove(change.phoneId());
      default -> throw invalid();
    }
  }

  private IllegalArgumentException invalid() {
    return new IllegalArgumentException("Invalid manager number change.");
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public void unreadable() {}
}
