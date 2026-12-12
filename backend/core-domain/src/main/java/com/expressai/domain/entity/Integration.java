package com.expressai.domain.entity;

import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A bot's connection to a third-party service (Google Calendar, Gmail). One row per
 * {@code (botId, type)} pair, mirroring the MVP Prisma constraint.
 */
public final class Integration {

  private final IntegrationId id;
  private final BotId botId;
  private final IntegrationType type;
  private boolean enabled;
  private OAuthTokens tokens;
  private SmtpCredentials smtpCredentials;
  private ImapEndpoint imapEndpoint;
  private String imapWatermark;
  private String calendarId;
  private String calendarName;

  private Integration(IntegrationId id, BotId botId, IntegrationType type) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.type = Objects.requireNonNull(type, "type");
    this.enabled = false;
  }

  public static Integration placeholder(IntegrationId id, BotId botId, IntegrationType type) {
    return new Integration(id, botId, type);
  }

  /** Connects an OAuth-backed integration (Google Calendar, Gmail). */
  public void connect(OAuthTokens tokens) {
    this.tokens = Objects.requireNonNull(tokens, "tokens").withoutGrantedScopes();
    this.smtpCredentials = null;
    this.enabled = true;
  }

  /** Connects a generic SMTP account (send-only), an alternative to Gmail OAuth. */
  public void connectSmtp(SmtpCredentials credentials) {
    this.smtpCredentials = Objects.requireNonNull(credentials, "credentials");
    this.tokens = null;
    this.imapEndpoint = null;
    this.imapWatermark = null;
    this.enabled = true;
  }

  public void disconnect() {
    this.tokens = null;
    this.smtpCredentials = null;
    this.imapEndpoint = null;
    this.imapWatermark = null;
    this.calendarId = null;
    this.calendarName = null;
    this.enabled = false;
  }

  /**
   * Points a Google Calendar integration at one calendar of the connected account (calendar
   * picker, 2026-09-05). {@code name} is the calendar's display name as Google reported it when
   * the owner chose it — a snapshot for the card, not a source of truth. Absent id = the
   * account's {@code primary} calendar; that fallback lives in the calendar port, not here.
   * Only a GOOGLE_CALENDAR integration can hold one. Survives a token refresh ({@link #connect})
   * and is cleared on {@link #disconnect()}.
   */
  public void chooseCalendar(String id, String name) {
    if (type != IntegrationType.GOOGLE_CALENDAR) {
      throw new IllegalStateException("only a Google Calendar integration can choose a calendar");
    }
    if (id == null || id.isBlank()) {
      throw new IllegalArgumentException("calendarId must not be blank");
    }
    this.calendarId = id.trim();
    this.calendarName = (name == null || name.isBlank()) ? null : name.trim();
  }

  /** Drops the calendar choice, back to the account's {@code primary}: used when a reconnect
   *  binds an account that can no longer write to the chosen calendar. */
  public void clearCalendarChoice() {
    this.calendarId = null;
    this.calendarName = null;
  }

  public Optional<String> calendarId() { return Optional.ofNullable(calendarId); }
  public Optional<String> calendarName() { return Optional.ofNullable(calendarName); }

  public void refreshAccessToken(String newAccessToken, Instant newExpiresAt) {
    if (tokens == null) {
      throw new IllegalStateException("cannot refresh — integration is not connected");
    }
    this.tokens = OAuthTokens.of(newAccessToken, tokens.refreshToken(), newExpiresAt);
  }

  public IntegrationId id() { return id; }
  public BotId botId() { return botId; }
  public IntegrationType type() { return type; }
  public boolean isEnabled() { return enabled; }
  public Optional<OAuthTokens> tokens() { return Optional.ofNullable(tokens); }
  public Optional<SmtpCredentials> smtpCredentials() { return Optional.ofNullable(smtpCredentials); }

  /** Enables inbox reading on an SMTP-connected integration. Requires SMTP credentials — the
   *  IMAP login reuses their username/password (spec: one secret, one mailbox identity). */
  public void enableImap(ImapEndpoint endpoint) {
    if (smtpCredentials == null) {
      throw new IllegalStateException("cannot enable IMAP — no SMTP credentials connected");
    }
    this.imapEndpoint = Objects.requireNonNull(endpoint, "endpoint");
  }

  /** Turns inbox reading off, keeping the SMTP send credentials. The watermark goes with it so a
   *  later re-enable starts at the mailbox end (never a historical re-scan). */
  public void disableImap() {
    this.imapEndpoint = null;
    this.imapWatermark = null;
  }

  public Optional<ImapEndpoint> imapEndpoint() { return Optional.ofNullable(imapEndpoint); }

  public Optional<ImapCredentials> imapCredentials() {
    if (imapEndpoint == null || smtpCredentials == null) return Optional.empty();
    return Optional.of(new ImapCredentials(
        imapEndpoint.host(), imapEndpoint.port(), imapEndpoint.security(),
        smtpCredentials.username(), smtpCredentials.password()));
  }

  public Optional<String> imapWatermark() { return Optional.ofNullable(imapWatermark); }

  /** Moves the reply-detection read position forward. Opaque to the domain (the adapter packs
   *  {@code uidvalidity:uid} into it); persisted so a restart does not re-scan. */
  public void advanceImapWatermark(String watermark) {
    if (imapEndpoint == null) {
      throw new IllegalStateException("cannot advance watermark — IMAP is not enabled");
    }
    this.imapWatermark = Objects.requireNonNull(watermark, "watermark");
  }

  /**
   * Stored Google OAuth credentials. Mirrors the JSON blob in the MVP {@code Integration.config}.
   * {@code grantedScopes} is what Google said was granted on the consent screen, set only on the
   * tokens returned by a code exchange (null everywhere else, and never persisted): it lets the
   * callback connect only the integrations whose permission the owner actually gave.
   */
  public record OAuthTokens(
      String accessToken, String refreshToken, Instant expiresAt, Set<String> grantedScopes) {

    private static final long REFRESH_BUFFER_SECONDS = 60;

    public OAuthTokens {
      if (accessToken == null || accessToken.isBlank()) {
        throw new IllegalArgumentException("accessToken must not be blank");
      }
      if (refreshToken == null || refreshToken.isBlank()) {
        throw new IllegalArgumentException("refreshToken must not be blank");
      }
      Objects.requireNonNull(expiresAt, "expiresAt");
      grantedScopes = grantedScopes == null ? null : Set.copyOf(grantedScopes);
    }

    public static OAuthTokens of(String access, String refresh, Instant expires) {
      return new OAuthTokens(access, refresh, expires, null);
    }

    public static OAuthTokens of(
        String access, String refresh, Instant expires, Set<String> grantedScopes) {
      return new OAuthTokens(access, refresh, expires, grantedScopes);
    }

    /** This credential without the granted-scope set: what is stored. */
    public OAuthTokens withoutGrantedScopes() {
      return new OAuthTokens(accessToken, refreshToken, expiresAt, null);
    }

    public boolean isExpiredAt(Instant now) {
      return !expiresAt.isAfter(now.plusSeconds(REFRESH_BUFFER_SECONDS));
    }
  }

  /** Transport security for an SMTP connection. */
  public enum SmtpSecurity {
    /** Plain connection, no TLS (test/localhost only). */
    NONE,
    /** Upgrade a plain connection with STARTTLS (typically port 587). */
    STARTTLS,
    /** Implicit TLS from the first byte (typically port 465). */
    SSL
  }

  /** IMAP endpoint for reading the same account the SMTP credentials send from. Host/port/security
   *  only — username and password are single-sourced from {@link SmtpCredentials}. */
  public record ImapEndpoint(String host, int port, SmtpSecurity security) {
    public ImapEndpoint {
      if (host == null || host.isBlank()) throw new IllegalArgumentException("host must not be blank");
      if (port < 1 || port > 65535) throw new IllegalArgumentException("port must be between 1 and 65535");
      Objects.requireNonNull(security, "security");
    }
  }

  /** The composed read credential: IMAP endpoint + the SMTP account's username/password. */
  public record ImapCredentials(
      String host, int port, SmtpSecurity security, String username, String password) {}

  /**
   * Credentials for a generic SMTP account used to send email on the bot owner's behalf, as an
   * alternative to {@link OAuthTokens Gmail OAuth}. The {@code password} is stored encrypted at
   * rest by the persistence layer; the domain holds it in plaintext.
   */
  public record SmtpCredentials(
      String host, int port, String username, String password, Email fromAddress,
      SmtpSecurity security) {

    public SmtpCredentials {
      if (host == null || host.isBlank()) {
        throw new IllegalArgumentException("host must not be blank");
      }
      if (port < 1 || port > 65535) {
        throw new IllegalArgumentException("port must be between 1 and 65535");
      }
      if (username == null || username.isBlank()) {
        throw new IllegalArgumentException("username must not be blank");
      }
      if (password == null || password.isBlank()) {
        throw new IllegalArgumentException("password must not be blank");
      }
      Objects.requireNonNull(fromAddress, "fromAddress");
      Objects.requireNonNull(security, "security");
    }
  }
}
