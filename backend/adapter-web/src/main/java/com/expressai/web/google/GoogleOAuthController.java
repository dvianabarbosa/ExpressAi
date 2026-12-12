package com.expressai.web.google;

import com.expressai.application.port.in.AnnounceChannelUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.CalendarGateway;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Integration.OAuthTokens;
import com.expressai.domain.enums.Connection;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/google")
public class GoogleOAuthController {

  private static final System.Logger log = System.getLogger(GoogleOAuthController.class.getName());

  private static final String CALENDAR_SCOPE = "https://www.googleapis.com/auth/calendar";
  private static final String GMAIL_SCOPE = "https://www.googleapis.com/auth/gmail.send";
  /** Connect targets accepted by /authorize. All start the same combined consent; the
   *  per-integration names are kept as aliases of GOOGLE for existing callers. */
  private static final Set<String> TARGETS = Set.of("GOOGLE", "GOOGLE_CALENDAR", "GMAIL");

  /** Where the owner lands after Google's screen. A closed set: never an address from the request. */
  enum ReturnTo { ASSISTANT, SETTINGS }

  private final GoogleOAuthClient oauth;
  private final BotRepository bots;
  private final IntegrationRepository integrations;
  private final IdGenerator ids;
  private final AnnounceChannelUseCase announceChannel;
  private final CalendarGateway calendar;
  private final ObjectMapper objectMapper;
  private final String appBaseUrl;

  public GoogleOAuthController(
      GoogleOAuthClient oauth,
      BotRepository bots,
      IntegrationRepository integrations,
      IdGenerator ids,
      AnnounceChannelUseCase announceChannel,
      CalendarGateway calendar,
      ObjectMapper objectMapper,
      @Value("${expressai.app.base-url}") String appBaseUrl) {
    this.oauth = oauth;
    this.bots = bots;
    this.integrations = integrations;
    this.calendar = calendar;
    this.ids = ids;
    this.announceChannel = announceChannel;
    this.objectMapper = objectMapper;
    this.appBaseUrl = stripTrailing(appBaseUrl);
  }

  @GetMapping("/authorize")
  public ResponseEntity<Void> authorize(
      @CurrentUser UserId userId,
      @RequestParam("botId") String botId,
      @RequestParam(value = "type", defaultValue = "GOOGLE") String type,
      @RequestParam(value = "returnTo", defaultValue = "SETTINGS") String returnTo) {
    if (!TARGETS.contains(type)) {
      throw new IllegalArgumentException("Unknown Google connect target");
    }
    ReturnTo target = parseReturnTo(returnTo);
    Bot bot = bots.findById(BotId.of(botId))
        .orElseThrow(() -> new IllegalArgumentException("Bot not found"));
    bot.assertOwnedBy(userId);

    Map<String, String> claims = new LinkedHashMap<>();
    claims.put("botId", botId);
    claims.put("type", type);
    claims.put("userId", userId.value());
    claims.put("returnTo", target.name());
    String stateJson;
    try {
      stateJson = objectMapper.writeValueAsString(claims);
    } catch (IOException e) {
      throw new RuntimeException(e);
    }
    String stateEncoded = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(stateJson.getBytes(StandardCharsets.UTF_8));
    String redirectUri = appBaseUrl + "/api/google/callback";
    String url = oauth.buildAuthorizationUrl(stateEncoded, redirectUri, currentEmailOrNull());

    return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(url)).build();
  }

  @GetMapping("/callback")
  public void callback(
      @RequestParam(value = "code", required = false) String code,
      @RequestParam(value = "state", required = false) String state,
      @RequestParam(value = "error", required = false) String error,
      HttpServletResponse response) throws IOException {
    Optional<Landing> landing = verifiedLanding(state);

    if (error != null || code == null || state == null) {
      // A cancel on Google's screen goes back to the page the owner started from, when the state
      // proves it was theirs; nothing is connected or changed.
      response.sendRedirect(landing.map(l -> l.url("cancelled", appBaseUrl))
          .orElse(appBaseUrl + "/dashboard"));
      return;
    }
    if (landing.isEmpty()) {
      response.sendRedirect(appBaseUrl + "/dashboard");
      return;
    }
    Landing target = landing.get();

    String redirectUri = appBaseUrl + "/api/google/callback";
    OAuthTokens tokens = oauth.exchangeCode(code, redirectUri);

    // A response that does not say what was granted is read as everything that was asked for.
    Set<String> granted = tokens.grantedScopes();
    boolean calendarGranted = granted == null || granted.contains(CALENDAR_SCOPE);
    boolean gmailGranted = granted == null || granted.contains(GMAIL_SCOPE);
    // An existing mailbox (SMTP server or Email account) keeps sending: Gmail is not connected.
    boolean mailboxPresent = integrations.findByBotIdAndType(target.botId(), IntegrationType.SMTP)
        .filter(Integration::isEnabled).isPresent();

    // One consent can grant both scopes, but it only REPLACES the connection the owner started it
    // for: the owner may pick another Google account on this screen, and a working Gmail (or
    // Calendar) must not be re-pointed at it as a side effect. A row that is not connected yet is
    // always filled; the combined GOOGLE target only ever fills missing ones.
    Set<Connection> connected = EnumSet.noneOf(Connection.class);
    if (calendarGranted && writes(target, IntegrationType.GOOGLE_CALENDAR)) {
      upsert(target.botId(), IntegrationType.GOOGLE_CALENDAR, tokens);
      connected.add(Connection.GOOGLE_CALENDAR);
    }
    if (gmailGranted && !mailboxPresent && writes(target, IntegrationType.GMAIL)) {
      upsert(target.botId(), IntegrationType.GMAIL, tokens);
      connected.add(Connection.GMAIL);
    }

    if (!connected.isEmpty()) announceChannel.announce(target.bot(), connected);

    boolean everythingAsked = calendarGranted && (gmailGranted || mailboxPresent);
    String result = connected.isEmpty() ? "cancelled" : everythingAsked ? "connected" : "partial";
    response.sendRedirect(target.url(result, appBaseUrl));
  }

  /** Whether this consent may write {@code type}: when it is not connected yet, or when the
   *  owner started the consent from that integration's own button. */
  private boolean writes(Landing target, IntegrationType type) {
    boolean connectedNow = integrations.findByBotIdAndType(target.botId(), type)
        .filter(Integration::isEnabled).isPresent();
    return !connectedNow || type.name().equals(target.type());
  }

  private void upsert(BotId botId, IntegrationType type, OAuthTokens tokens) {
    Integration integration = integrations.findByBotIdAndType(botId, type)
        .orElseGet(() -> Integration.placeholder(IntegrationId.of(ids.newId()), botId, type));
    integration.connect(tokens);
    if (type == IntegrationType.GOOGLE_CALENDAR) keepChoiceOnlyIfStillWritable(integration, tokens);
    integrations.save(integration);
  }

  /** A reconnect may bind a different Google account; a calendar chosen under the old one would
   *  then 404 on every booking and read. Keep the choice only if the new account can still write
   *  to it; otherwise fall back to its primary. An unreadable list keeps the choice (transient). */
  private void keepChoiceOnlyIfStillWritable(Integration integration, OAuthTokens tokens) {
    String chosen = integration.calendarId().orElse(null);
    if (chosen == null) return;
    try {
      boolean stillWritable = calendar.listCalendars(tokens.accessToken()).stream()
          .anyMatch(c -> c.id().equals(chosen) && c.writable());
      if (!stillWritable) integration.clearCalendarChoice();
    } catch (RuntimeException ex) {
      log.log(System.Logger.Level.WARNING, "[google-connect] could not re-check the chosen calendar "
          + "for bot " + integration.botId().value() + ": " + ex.getClass().getSimpleName());
    }
  }

  /** The page to return to, only when the state decodes, is the signed-in user's and names one of
   *  their bots. */
  private Optional<Landing> verifiedLanding(String state) {
    if (state == null) return Optional.empty();
    StateClaims claims;
    try {
      String json = new String(Base64.getUrlDecoder().decode(state), StandardCharsets.UTF_8);
      claims = objectMapper.readValue(json, StateClaims.class);
    } catch (IllegalArgumentException | IOException e) {
      return Optional.empty();
    }
    UserId currentUser = currentUserIdOrNull();
    if (currentUser == null || !currentUser.value().equals(claims.userId)) return Optional.empty();
    if (claims.botId == null) return Optional.empty();

    Optional<Bot> botOpt = bots.findById(BotId.of(claims.botId));
    if (botOpt.isEmpty() || !botOpt.get().ownerId().equals(currentUser)) return Optional.empty();

    ReturnTo returnTo;
    try {
      returnTo = claims.returnTo == null ? ReturnTo.SETTINGS : ReturnTo.valueOf(claims.returnTo);
    } catch (IllegalArgumentException e) {
      returnTo = ReturnTo.SETTINGS;
    }
    String type = TARGETS.contains(claims.type) ? claims.type : "GOOGLE";
    return Optional.of(new Landing(botOpt.get(), returnTo, type));
  }

  private static ReturnTo parseReturnTo(String value) {
    try {
      return ReturnTo.valueOf(value);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("Unknown returnTo");
    }
  }

  private record Landing(Bot bot, ReturnTo returnTo, String type) {
    BotId botId() { return bot.id(); }

    String url(String result, String base) {
      String path = "/dashboard/bots/" + bot.id().value()
          + (returnTo == ReturnTo.ASSISTANT ? "" : "/settings");
      return base + path + "?google=" + result;
    }
  }

  private static UserId currentUserIdOrNull() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !auth.isAuthenticated()) return null;
    if (auth.getPrincipal() instanceof AuthenticatedUser principal) {
      return principal.userId();
    }
    return null;
  }

  private static String currentEmailOrNull() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser principal) {
      return principal.email();
    }
    return null;
  }

  private static String stripTrailing(String url) {
    return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
  }

  @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
  public record StateClaims(String botId, String type, String userId, String returnTo) {

    @com.fasterxml.jackson.annotation.JsonCreator
    public StateClaims(
        @com.fasterxml.jackson.annotation.JsonProperty("botId") String botId,
        @com.fasterxml.jackson.annotation.JsonProperty("type") String type,
        @com.fasterxml.jackson.annotation.JsonProperty("userId") String userId,
        @com.fasterxml.jackson.annotation.JsonProperty("returnTo") String returnTo) {
      this.botId = botId;
      this.type = type;
      this.userId = userId;
      this.returnTo = returnTo;
    }
  }
}
