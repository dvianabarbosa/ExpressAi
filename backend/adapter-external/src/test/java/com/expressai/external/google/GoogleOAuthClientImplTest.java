package com.expressai.external.google;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.domain.entity.Integration.OAuthTokens;
import java.time.Instant;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class GoogleOAuthClientImplTest {

  private RestTemplate restTemplate;
  private MockRestServiceServer server;
  private GoogleOAuthClient client;

  @BeforeEach
  void setUp() {
    restTemplate = new RestTemplate();
    server = MockRestServiceServer.bindTo(restTemplate).build();
    RestClient rest = RestClient.builder()
        .baseUrl("https://oauth2.googleapis.test")
        .requestFactory(restTemplate.getRequestFactory())
        .build();
    Instant fixedNow = Instant.parse("2026-04-28T10:00:00Z");
    client = new GoogleOAuthClientImpl(
        rest,
        "https://accounts.google.test/o/oauth2/v2/auth",
        "client-123",
        "secret-456",
        () -> fixedNow);
  }

  @Test
  void buildAuthorizationUrlAsksForCalendarAndGmailSendInOneConsent() {
    String url = client.buildAuthorizationUrl(
        "encoded-state", "https://app.test/api/google/callback", "alice@example.com");

    assertThat(url)
        .startsWith("https://accounts.google.test/o/oauth2/v2/auth?")
        .contains("client_id=client-123")
        .contains("redirect_uri=https%3A%2F%2Fapp.test%2Fapi%2Fgoogle%2Fcallback")
        .contains("response_type=code")
        .contains("scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fcalendar"
            + "+https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fgmail.send")
        .contains("access_type=offline")
        .contains("prompt=consent")
        .contains("login_hint=alice%40example.com")
        .contains("state=encoded-state");
    assertThat(url).doesNotContain("gmail.readonly").doesNotContain("gmail.modify");
    // The granted set must be what the owner allowed on this screen, not the account's union.
    assertThat(url).doesNotContain("include_granted_scopes");
  }

  @Test
  void buildAuthorizationUrlOmitsLoginHintWhenThereIsNone() {
    String url = client.buildAuthorizationUrl(
        "s", "https://app.test/api/google/callback", null);
    assertThat(url).doesNotContain("login_hint");
  }

  @Test
  void exchangeCodeReadsTheGrantedScopes() {
    server.expect(requestTo("https://oauth2.googleapis.test/token"))
        .andRespond(withSuccess(
            "{\"access_token\":\"a\",\"refresh_token\":\"r\",\"expires_in\":3600,"
                + "\"scope\":\"https://www.googleapis.com/auth/calendar\"}",
            MediaType.APPLICATION_JSON));
    server.expect(requestTo("https://oauth2.googleapis.test/token"))
        .andRespond(withSuccess(
            "{\"access_token\":\"a\",\"refresh_token\":\"r\",\"expires_in\":3600,"
                + "\"scope\":\"https://www.googleapis.com/auth/calendar "
                + "https://www.googleapis.com/auth/gmail.send\"}",
            MediaType.APPLICATION_JSON));
    server.expect(requestTo("https://oauth2.googleapis.test/token"))
        .andRespond(withSuccess(
            "{\"access_token\":\"a\",\"refresh_token\":\"r\",\"expires_in\":3600}",
            MediaType.APPLICATION_JSON));

    assertThat(client.exchangeCode("c", "u").grantedScopes())
        .containsExactly("https://www.googleapis.com/auth/calendar");
    assertThat(client.exchangeCode("c", "u").grantedScopes())
        .containsExactlyInAnyOrder("https://www.googleapis.com/auth/calendar",
            "https://www.googleapis.com/auth/gmail.send");
    assertThat(client.exchangeCode("c", "u").grantedScopes()).isNull();
  }

  @Test
  void exchangeCodePostsAuthorizationCodeGrantAndReturnsTokens() {
    server.expect(requestTo("https://oauth2.googleapis.test/token"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Content-Type", Matchers.containsString("application/x-www-form-urlencoded")))
        .andExpect(content().string(Matchers.allOf(
            Matchers.containsString("grant_type=authorization_code"),
            Matchers.containsString("code=auth-code-789"),
            Matchers.containsString("client_id=client-123"),
            Matchers.containsString("client_secret=secret-456"),
            Matchers.containsString("redirect_uri=https%3A%2F%2Fapp.test%2Fapi%2Fgoogle%2Fcallback"))))
        .andRespond(withSuccess(
            "{\"access_token\":\"acc-1\",\"refresh_token\":\"ref-1\","
                + "\"expires_in\":3600,\"token_type\":\"Bearer\"}",
            MediaType.APPLICATION_JSON));

    OAuthTokens tokens = client.exchangeCode(
        "auth-code-789", "https://app.test/api/google/callback");

    assertThat(tokens.accessToken()).isEqualTo("acc-1");
    assertThat(tokens.refreshToken()).isEqualTo("ref-1");
    assertThat(tokens.expiresAt()).isEqualTo(Instant.parse("2026-04-28T11:00:00Z"));
  }

  @Test
  void refreshPreservesExistingRefreshTokenWhenGoogleOmitsIt() {
    server.expect(requestTo("https://oauth2.googleapis.test/token"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().string(Matchers.allOf(
            Matchers.containsString("grant_type=refresh_token"),
            Matchers.containsString("refresh_token=ref-old"),
            Matchers.containsString("client_id=client-123"))))
        .andRespond(withSuccess(
            "{\"access_token\":\"acc-new\",\"expires_in\":1800,\"token_type\":\"Bearer\"}",
            MediaType.APPLICATION_JSON));

    OAuthTokens current = OAuthTokens.of(
        "acc-old", "ref-old", Instant.parse("2026-04-28T09:50:00Z"));

    OAuthTokens refreshed = client.refresh(current);

    assertThat(refreshed.accessToken()).isEqualTo("acc-new");
    assertThat(refreshed.refreshToken()).isEqualTo("ref-old");
    assertThat(refreshed.expiresAt()).isEqualTo(Instant.parse("2026-04-28T10:30:00Z"));
  }

  @Test
  void refreshHonorsRotatedRefreshTokenWhenPresent() {
    server.expect(requestTo("https://oauth2.googleapis.test/token"))
        .andRespond(withSuccess(
            "{\"access_token\":\"acc-new\",\"refresh_token\":\"ref-rotated\","
                + "\"expires_in\":3600}",
            MediaType.APPLICATION_JSON));

    OAuthTokens current = OAuthTokens.of(
        "acc-old", "ref-old", Instant.parse("2026-04-28T09:50:00Z"));

    OAuthTokens refreshed = client.refresh(current);

    assertThat(refreshed.refreshToken()).isEqualTo("ref-rotated");
  }
}
