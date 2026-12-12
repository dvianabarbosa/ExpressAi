package com.expressai.application.service;

import com.expressai.application.port.in.ConnectStripeUseCase;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.StripeConnectedAccountRepository;
import com.expressai.application.port.out.StripeGateway;
import com.expressai.application.port.out.StripeGateway.OAuthExchangeResult;
import com.expressai.domain.entity.StripeConnectedAccount;
import com.expressai.domain.id.UserId;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Drives Stripe Connect onboarding for an operator. The state token is the base64url encoding of
 * {@code userId\nnonce} — a CSRF-binding pair that lets the callback verify the principal hasn't
 * drifted between the authorize-redirect and the code-exchange callback. Kept hand-rolled (no
 * JSON) so the use case stays framework-thin.
 *
 * <p>Replacing an existing connection (operator deauthorized and re-connected) is an upsert by
 * design — {@link StripeConnectedAccountRepository#save} keys on {@code user_id}.
 */
@Service
public final class ConnectStripeService implements ConnectStripeUseCase {

  private final StripeGateway gateway;
  private final StripeConnectedAccountRepository accounts;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  public ConnectStripeService(
      StripeGateway gateway, StripeConnectedAccountRepository accounts, Clock clock) {
    this.gateway = Objects.requireNonNull(gateway, "gateway");
    this.accounts = Objects.requireNonNull(accounts, "accounts");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public StartResult start(UserId userId, String redirectUri) {
    Objects.requireNonNull(userId, "userId");
    Objects.requireNonNull(redirectUri, "redirectUri");
    String state = encodeState(userId.value(), newNonce());
    String url = gateway.buildConnectAuthorizeUrl(state, redirectUri);
    return new StartResult(url, state);
  }

  @Override
  public Optional<CompleteResult> complete(UserId userId, String code, String state) {
    Objects.requireNonNull(userId, "userId");
    if (code == null || code.isBlank() || state == null || state.isBlank()) {
      return Optional.empty();
    }
    Optional<String> stateUserId = decodeStateUserId(state);
    if (stateUserId.isEmpty() || !stateUserId.get().equals(userId.value())) {
      return Optional.empty();
    }
    OAuthExchangeResult exchanged;
    try {
      exchanged = gateway.exchangeConnectCode(code);
    } catch (RuntimeException e) {
      return Optional.empty();
    }
    // Upsert: a re-connection (existing row) replaces credentials and resets any prior
    // deauthorization marker, since connect() always builds a fresh, active record.
    StripeConnectedAccount account =
        StripeConnectedAccount.connect(
            userId,
            exchanged.stripeAccountId(),
            exchanged.scope(),
            exchanged.livemode(),
            clock.now());
    accounts.save(account);
    return Optional.of(
        new CompleteResult(exchanged.stripeAccountId().value(), exchanged.livemode()));
  }

  @Override
  public void disconnect(UserId userId) {
    Objects.requireNonNull(userId, "userId");
    accounts
        .findByUserId(userId)
        .filter(StripeConnectedAccount::isActive)
        .ifPresent(
            account -> {
              account.deauthorize(clock.now());
              accounts.save(account);
            });
  }

  // ── State encoding ────────────────────────────────────────────────────────

  private static String encodeState(String userId, String nonce) {
    String raw = userId + "\n" + nonce;
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
  }

  private static Optional<String> decodeStateUserId(String state) {
    byte[] decoded;
    try {
      decoded = Base64.getUrlDecoder().decode(state);
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
    String raw = new String(decoded, StandardCharsets.UTF_8);
    int sep = raw.indexOf('\n');
    if (sep <= 0 || sep == raw.length() - 1) {
      return Optional.empty();
    }
    return Optional.of(raw.substring(0, sep));
  }

  private String newNonce() {
    byte[] bytes = new byte[16];
    random.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }
}
