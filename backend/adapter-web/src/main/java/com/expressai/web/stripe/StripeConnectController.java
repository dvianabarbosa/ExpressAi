package com.expressai.web.stripe;

import com.expressai.application.port.in.ConnectStripeUseCase;
import com.expressai.application.port.in.ConnectStripeUseCase.CompleteResult;
import com.expressai.application.port.in.ConnectStripeUseCase.StartResult;
import com.expressai.application.port.out.StripeConnectedAccountRepository;
import com.expressai.domain.entity.StripeConnectedAccount;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUser;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stripe Connect OAuth endpoints, mirroring the Google OAuth flow already in this codebase:
 *
 * <ul>
 *   <li>{@code GET /api/stripe/connect/authorize} — authenticated; 302 to Stripe's authorize page.
 *   <li>{@code GET /api/stripe/connect/callback} — permitAll (Stripe redirects from outside); the
 *       session cookie is what re-binds the principal. Verifies state, exchanges code, redirects
 *       back to the dashboard.
 *   <li>{@code GET /api/stripe/connect/status} — authenticated; returns the current link state.
 *   <li>{@code POST /api/stripe/connect/disconnect} — authenticated; marks the link deauthorized
 *       locally. Idempotent.
 * </ul>
 */
@RestController
@RequestMapping("/api/stripe/connect")
public class StripeConnectController {

  private final ConnectStripeUseCase connect;
  private final StripeConnectedAccountRepository accounts;
  private final String redirectUri;
  private final String appBaseUrl;

  public StripeConnectController(
      ConnectStripeUseCase connect,
      StripeConnectedAccountRepository accounts,
      @Value("${expressai.stripe.oauth-redirect-url:}") String redirectUri,
      @Value("${expressai.app.base-url}") String appBaseUrl) {
    this.connect = connect;
    this.accounts = accounts;
    this.redirectUri = redirectUri;
    this.appBaseUrl = stripTrailing(appBaseUrl);
  }

  @GetMapping("/authorize")
  public ResponseEntity<Void> authorize(@CurrentUser UserId userId) {
    if (redirectUri.isBlank()) {
      // Configuration missing — surface 503 so the frontend can show a "contact support" state.
      return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
    }
    StartResult result = connect.start(userId, redirectUri);
    return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(result.authorizeUrl())).build();
  }

  @GetMapping("/callback")
  public void callback(
      @RequestParam(value = "code", required = false) String code,
      @RequestParam(value = "state", required = false) String state,
      @RequestParam(value = "error", required = false) String error,
      HttpServletResponse response) throws IOException {
    UserId currentUser = currentUserIdOrNull();
    if (currentUser == null || error != null || code == null || state == null) {
      response.sendRedirect(appBaseUrl + "/dashboard");
      return;
    }
    Optional<CompleteResult> result = connect.complete(currentUser, code, state);
    if (result.isEmpty()) {
      response.sendRedirect(appBaseUrl + "/dashboard?stripe=error");
      return;
    }
    response.sendRedirect(appBaseUrl + "/dashboard?stripe=connected");
  }

  @GetMapping("/status")
  public ResponseEntity<StatusResponse> status(@CurrentUser UserId userId) {
    return ResponseEntity.ok(
        accounts
            .findByUserId(userId)
            .map(StripeConnectController::toStatus)
            .orElseGet(StatusResponse::disconnected));
  }

  @PostMapping("/disconnect")
  public ResponseEntity<Void> disconnect(@CurrentUser UserId userId) {
    connect.disconnect(userId);
    return ResponseEntity.noContent().build();
  }

  // ── Helpers ─────────────────────────────────────────────────────────────

  private static StatusResponse toStatus(StripeConnectedAccount account) {
    return new StatusResponse(
        account.isActive(),
        account.stripeAccountId().value(),
        account.livemode(),
        account.connectedAt(),
        account.deauthorizedAt().orElse(null));
  }

  private static UserId currentUserIdOrNull() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !auth.isAuthenticated()) return null;
    if (auth.getPrincipal() instanceof AuthenticatedUser principal) {
      return principal.userId();
    }
    return null;
  }

  private static String stripTrailing(String url) {
    return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
  }

  public record StatusResponse(
      boolean connected,
      String stripeAccountId,
      boolean livemode,
      Instant connectedAt,
      Instant deauthorizedAt) {

    static StatusResponse disconnected() {
      return new StatusResponse(false, null, false, null, null);
    }
  }
}
