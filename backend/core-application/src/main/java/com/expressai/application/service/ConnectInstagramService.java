package com.expressai.application.service;

import com.expressai.domain.enums.ConversationChannel;
import com.expressai.application.port.in.AnnounceChannelUseCase;
import com.expressai.application.port.in.ConnectInstagramUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.InstagramOAuthClient;
import com.expressai.application.port.out.InstagramOAuthClient.LongLivedToken;
import com.expressai.application.port.out.InstagramOAuthClient.Profile;
import com.expressai.application.port.out.InstagramOAuthClient.ShortLivedToken;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public final class ConnectInstagramService implements ConnectInstagramUseCase {

  private static final Logger log = System.getLogger(ConnectInstagramService.class.getName());

  private final BotRepository bots;
  private final InstagramOAuthClient oauth;
  private final InstagramGateway instagram;
  private final Clock clock;
  private final AnnounceChannelUseCase announceChannel;

  public ConnectInstagramService(
      BotRepository bots, InstagramOAuthClient oauth, InstagramGateway instagram, Clock clock,
      AnnounceChannelUseCase announceChannel) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.oauth = Objects.requireNonNull(oauth, "oauth");
    this.instagram = Objects.requireNonNull(instagram, "instagram");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.announceChannel = Objects.requireNonNull(announceChannel, "announceChannel");
  }

  @Override
  public void assertCanConnect(UserId requesterId, BotId botId) {
    requireOwnedCapableBot(requesterId, botId);
  }

  /** Assumed lifetime when Meta issues an already-long-lived token without an {@code expires_in}:
   *  the documented long-lived token lifetime. The daily refresh job renews it well before then. */
  static final long DEFAULT_LONG_LIVED_SECONDS = Duration.ofDays(60).toSeconds();

  /** Anything above this is already long-lived — exchanging again is pointless (and Meta rejects
   *  it); at or below it is the classic 1h short-lived token that must be exchanged. */
  private static final long SHORT_LIVED_MAX_SECONDS = Duration.ofDays(1).toSeconds();

  @Override
  public Bot connect(Command command) {
    Bot bot = requireOwnedCapableBot(command.requesterId(), command.botId());

    ShortLivedToken shortToken = oauth.exchangeCode(command.code(), command.redirectUri());
    LongLivedToken longToken = toLongLived(shortToken);

    // The routing key must be the PROFESSIONAL account id (/me's user_id, 17841…): message
    // webhooks address the account by it. The code exchange returns the app-scoped id instead
    // (observed 2026-07-10: webhooks silently missed a bot keyed on it), so it is only the
    // fallback for the crippled-token case where /me is refused; the /me username is
    // best-effort either way and must never fail the connect.
    String userId = null;
    String username = null;
    try {
      Profile profile = oauth.fetchMe(longToken.accessToken());
      userId = blankToNull(profile.userId());
      username = profile.username();
    } catch (RuntimeException e) {
      log.log(Level.WARNING,
          "instagram /me lookup failed for bot {0} — falling back to the app-scoped id: {1}",
          bot.id().value(), e.getMessage());
    }
    if (userId == null) {
      userId = blankToNull(shortToken.userId());
    }
    if (userId == null) {
      throw new IllegalStateException("instagram login returned no account id");
    }

    Optional<Bot> existing = bots.findByInstagramUserId(userId);
    if (existing.isPresent() && !existing.get().id().equals(bot.id())) {
      throw new IllegalStateException(
          "This Instagram account is already connected to another bot.");
    }

    // Per-account webhook subscription. Best-effort: Meta rejects this call too for some
    // Instagram-Login tokens (400 code 100 "Unsupported request") while still delivering
    // message webhooks through the app-level subscription — a refused subscribe must not
    // block the connect. If DMs don't arrive, this warning is the first place to look.
    try {
      instagram.subscribeApp(longToken.accessToken());
    } catch (RuntimeException e) {
      log.log(Level.WARNING,
          "instagram subscribed_apps failed for bot {0} — relying on app-level webhook: {1}",
          bot.id().value(), e.getMessage());
    }

    Instant now = clock.now();
    Instant expiresAt = now.plusSeconds(longToken.expiresInSeconds());
    bot.connectInstagram(userId, username, longToken.accessToken(), expiresAt, now);
    Bot saved = bots.save(bot);
    announceChannel.announce(saved, ConversationChannel.INSTAGRAM);
    return saved;
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value;
  }

  /** Business Login has been observed to return an already-long-lived token straight from the
   *  code exchange (Meta then rejects {@code ig_exchange_token} with "Unsupported request").
   *  Only exchange when the token looks short-lived; keep the issued token otherwise. */
  private LongLivedToken toLongLived(ShortLivedToken issued) {
    Long expiresIn = issued.expiresInSeconds();
    if (expiresIn != null && expiresIn > SHORT_LIVED_MAX_SECONDS) {
      return new LongLivedToken(issued.accessToken(), expiresIn);
    }
    try {
      return oauth.exchangeForLongLived(issued.accessToken());
    } catch (InstagramOAuthClient.TokenNotExchangeableException e) {
      return new LongLivedToken(
          issued.accessToken(),
          expiresIn != null ? expiresIn : DEFAULT_LONG_LIVED_SECONDS);
    }
  }

  private Bot requireOwnedCapableBot(UserId requesterId, BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    if (!bot.hasCapability(Bot.CAPABILITY_INSTAGRAM)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INSTAGRAM);
    }
    return bot;
  }
}
