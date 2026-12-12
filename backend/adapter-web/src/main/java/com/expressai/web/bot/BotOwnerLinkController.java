package com.expressai.web.bot;

import com.expressai.application.port.in.BotAdminLinkUseCase;
import com.expressai.application.port.in.BotAdminLinkUseCase.LinkStatus;
import com.expressai.application.port.in.BotAdminLinkUseCase.MintedCode;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.CurrentUser;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The dashboard side of the PER-BOT admin-link handshake:
 *
 * <ul>
 *   <li>{@code POST /api/bots/{id}/owner-link/code} — mint a 6-digit code (10-min TTL) the
 *       owner texts to THIS bot.
 *   <li>{@code GET /api/bots/{id}/owner-link} — link state (masked number only) plus the two
 *       email prerequisites the confirmation depends on, so the UI can explain what is missing
 *       before a code is texted.
 *   <li>{@code DELETE /api/bots/{id}/owner-link} — unlink; the number reverts to a customer of
 *       this bot (links to other bots are untouched).
 *   <li>{@code POST /api/bots/{id}/owner-link/reset-context} — the admin agent forgets the
 *       owner thread so far (bubbles stay; only the model's view is cleared). Twin of texting
 *       {@code /reset} to the bot.
 * </ul>
 *
 * <p>Every call is authorized against the bot's owner in the use case
 * ({@code Bot.assertOwnedBy} → 403).
 */
@RestController
@RequestMapping("/api/bots/{botId}/owner-link")
public class BotOwnerLinkController {

  private final BotAdminLinkUseCase adminLink;

  public BotOwnerLinkController(BotAdminLinkUseCase adminLink) {
    this.adminLink = adminLink;
  }

  @PostMapping("/code")
  public ResponseEntity<MintedCode> mint(
      @CurrentUser UserId userId, @PathVariable String botId) {
    return ResponseEntity.ok(adminLink.mint(userId, BotId.of(botId)));
  }

  @GetMapping
  public ResponseEntity<LinkStatus> status(
      @CurrentUser UserId userId, @PathVariable String botId) {
    return ResponseEntity.ok(adminLink.status(userId, BotId.of(botId)));
  }

  @DeleteMapping
  public ResponseEntity<Void> unlink(
      @CurrentUser UserId userId, @PathVariable String botId) {
    adminLink.unlink(userId, BotId.of(botId));
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/reset-context")
  public ResponseEntity<Void> resetContext(
      @CurrentUser UserId userId, @PathVariable String botId) {
    adminLink.resetContext(userId, BotId.of(botId));
    return ResponseEntity.noContent().build();
  }
}
