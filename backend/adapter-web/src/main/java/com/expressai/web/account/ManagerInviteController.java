package com.expressai.web.account;

import com.expressai.application.port.in.ManagerInviteUseCase;
import com.expressai.application.port.in.ManagerInviteUseCase.Status;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/account/manager-invite")
public class ManagerInviteController {
  private final ManagerInviteUseCase invites;

  public ManagerInviteController(ManagerInviteUseCase invites) {
    this.invites = invites;
  }

  record Request(String phone) {
    @Override public String toString() { return "Manager invitation"; }
  }

  @GetMapping
  public Status status(@CurrentUser UserId user) {
    return invites.status(user);
  }

  @PostMapping
  public Status invite(@CurrentUser UserId user, @RequestBody Request request) {
    return invites.invite(user, request.phone());
  }
}
