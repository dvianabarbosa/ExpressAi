package com.expressai.web.account;

import com.expressai.application.port.in.ManagerStartUseCase;
import com.expressai.application.port.in.ManagerStartUseCase.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** For the web app only (internal token): the visitor of the landing page has no session. */
@RestController
@RequestMapping("/api/internal/start")
public class ManagerStartController {
  private final ManagerStartUseCase starts;

  public ManagerStartController(ManagerStartUseCase starts) {
    this.starts = starts;
  }

  record Request(String phone, String visitor) {
    @Override public String toString() { return "Start request"; }
  }
  record Started(Result state) {}
  record Available(boolean available) {}
  record Address(String email) {
    @Override public String toString() { return "Account check"; }
  }
  record Account(boolean exists) {}

  @GetMapping
  public Available available() {
    return new Available(starts.available());
  }

  @PostMapping
  public Started start(@RequestBody Request request) {
    return new Started(starts.start(request.phone(), request.visitor()));
  }

  @PostMapping("/account")
  public Account account(@RequestBody Address address) {
    return new Account(starts.hasAccount(address.email()));
  }
}
