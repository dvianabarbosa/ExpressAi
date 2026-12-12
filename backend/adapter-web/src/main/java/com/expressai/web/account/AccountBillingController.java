package com.expressai.web.account;

import com.expressai.application.port.in.GetAccountBillingUseCase;
import com.expressai.application.port.in.GetAccountBillingUseCase.Billing;
import com.expressai.application.port.in.OpenBillingPortalUseCase;
import com.expressai.application.port.in.StartSubscriptionCheckoutUseCase;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.CurrentUser;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Billing endpoints for the authenticated account:
 *
 * <ul>
 *   <li>{@code GET /api/account/billing} — current plan, usage, limits, features (read-only).
 *   <li>{@code POST /api/account/billing/checkout?plan=PRO} — start a Stripe Checkout, returns URL.
 *   <li>{@code POST /api/account/billing/portal} — open the Stripe Billing Portal, returns URL.
 * </ul>
 */
@RestController
@RequestMapping("/api/account/billing")
public class AccountBillingController {

  private final GetAccountBillingUseCase billing;
  private final StartSubscriptionCheckoutUseCase startCheckout;
  private final OpenBillingPortalUseCase openPortal;

  public AccountBillingController(
      GetAccountBillingUseCase billing,
      StartSubscriptionCheckoutUseCase startCheckout,
      OpenBillingPortalUseCase openPortal) {
    this.billing = billing;
    this.startCheckout = startCheckout;
    this.openPortal = openPortal;
  }

  @GetMapping
  public ResponseEntity<Billing> get(@CurrentUser UserId userId) {
    return ResponseEntity.ok(billing.forUser(userId));
  }

  @PostMapping("/checkout")
  public ResponseEntity<Map<String, String>> checkout(
      @CurrentUser UserId userId, @RequestParam("plan") String plan) {
    Plan target;
    try {
      target = Plan.valueOf(plan.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown plan: " + plan);
    }
    try {
      return ResponseEntity.ok(Map.of("url", startCheckout.start(userId, target).checkoutUrl()));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  @PostMapping("/portal")
  public ResponseEntity<Map<String, String>> portal(@CurrentUser UserId userId) {
    try {
      return ResponseEntity.ok(Map.of("url", openPortal.open(userId).portalUrl()));
    } catch (IllegalStateException e) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    }
  }
}
