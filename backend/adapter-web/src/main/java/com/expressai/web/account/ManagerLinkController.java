package com.expressai.web.account;

import com.expressai.web.security.CurrentUser;
import com.expressai.domain.id.UserId;
import org.springframework.web.bind.annotation.DeleteMapping;
import com.expressai.application.port.in.ManagerLinkUseCase;
import com.expressai.application.port.in.ManagerLinkUseCase.Preview;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Only the confirmation endpoints are public. The token (256-bit random, only its
 * hash stored) is the whole credential — the owner opens the email link on whatever device their
 * inbox lives on, so there is no session to demand. The page GETs the preview and the Confirm
 * button POSTs; the state change deliberately does NOT happen on GET so an email scanner
 * pre-fetching the link cannot complete the handshake.
 */
@RestController
@RequestMapping("/api")
public class ManagerLinkController {

  private final ManagerLinkUseCase links;

  public ManagerLinkController(ManagerLinkUseCase links) {
    this.links = links;
  }

  @GetMapping("/manager-link/confirm/{token}")
  public ResponseEntity<Preview> preview(@PathVariable String token) {
    return ResponseEntity.of(links.preview(token));
  }

  @PostMapping("/manager-link/confirm/{token}")
  public ResponseEntity<Preview> confirm(@PathVariable String token) {
    return ResponseEntity.of(links.confirm(token));
  }

  @GetMapping("/account/manager-link")
  public ManagerLinkUseCase.Status status(@CurrentUser UserId user) {
    return links.status(user);
  }

  @PostMapping("/account/manager-link/code")
  public ManagerLinkUseCase.Code mint(@CurrentUser UserId user) {
    return links.mint(user);
  }

  @DeleteMapping("/account/manager-link")
  public ResponseEntity<Void> unlink(@CurrentUser UserId user) {
    links.unlink(user);
    return ResponseEntity.noContent().build();
  }
}
