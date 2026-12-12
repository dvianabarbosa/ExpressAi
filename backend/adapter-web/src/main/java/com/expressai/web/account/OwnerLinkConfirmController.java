package com.expressai.web.account;

import com.expressai.application.port.in.ConfirmOwnerLinkUseCase;
import com.expressai.application.port.in.ConfirmOwnerLinkUseCase.LinkPreview;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public endpoints behind the owner-link confirmation email. The token (256-bit random, only its
 * hash stored) is the whole credential — the owner opens the email link on whatever device their
 * inbox lives on, so there is no session to demand. The page GETs the preview and the Confirm
 * button POSTs; the state change deliberately does NOT happen on GET so an email scanner
 * pre-fetching the link cannot complete the handshake.
 */
@RestController
@RequestMapping("/api/owner-link/confirm")
public class OwnerLinkConfirmController {

  private final ConfirmOwnerLinkUseCase confirmLink;

  public OwnerLinkConfirmController(ConfirmOwnerLinkUseCase confirmLink) {
    this.confirmLink = confirmLink;
  }

  @GetMapping("/{token}")
  public ResponseEntity<LinkPreview> preview(@PathVariable String token) {
    return ResponseEntity.of(confirmLink.preview(token));
  }

  @PostMapping("/{token}")
  public ResponseEntity<LinkPreview> confirm(@PathVariable String token) {
    return ResponseEntity.of(confirmLink.confirm(token));
  }
}
