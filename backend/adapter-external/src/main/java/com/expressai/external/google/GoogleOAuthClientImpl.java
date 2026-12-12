package com.expressai.external.google;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.domain.entity.Integration.OAuthTokens;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

@Component
public class GoogleOAuthClientImpl implements GoogleOAuthClient {

  private static final String CALENDAR_SCOPE = "https://www.googleapis.com/auth/calendar";
  private static final String GMAIL_SCOPE = "https://www.googleapis.com/auth/gmail.send";
  private static final long DEFAULT_EXPIRES_IN_SECONDS = 3600L;

  private final RestClient client;
  private final String authorizationEndpoint;
  private final String clientId;
  private final String clientSecret;
  private final Clock clock;

  public GoogleOAuthClientImpl(
      RestClient googleOAuthRestClient,
      @Value("${expressai.google.oauth.authorization-endpoint:https://accounts.google.com/o/oauth2/v2/auth}")
          String authorizationEndpoint,
      @Value("${expressai.google.client-id}") String clientId,
      @Value("${expressai.google.client-secret}") String clientSecret,
      Clock clock) {
    this.client = googleOAuthRestClient;
    this.authorizationEndpoint = authorizationEndpoint;
    this.clientId = clientId;
    this.clientSecret = clientSecret;
    this.clock = clock;
  }

  @Override
  public String buildAuthorizationUrl(String state, String redirectUri, String loginHint) {
    StringBuilder qs = new StringBuilder();
    appendParam(qs, "client_id", clientId);
    appendParam(qs, "redirect_uri", redirectUri);
    appendParam(qs, "response_type", "code");
    appendParam(qs, "scope", CALENDAR_SCOPE + " " + GMAIL_SCOPE);
    appendParam(qs, "access_type", "offline");
    // No include_granted_scopes: with it, Google's `scope` answer is the union of everything this
    // account ever granted the app (another assistant's Gmail included), and the callback would
    // read a permission the owner did not give on THIS screen as given. prompt=consent re-asks.
    appendParam(qs, "prompt", "consent");
    if (loginHint != null && !loginHint.isBlank()) appendParam(qs, "login_hint", loginHint);
    appendParam(qs, "state", state);
    return authorizationEndpoint + "?" + qs;
  }

  @Override
  public OAuthTokens exchangeCode(String code, String redirectUri) {
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("code", code);
    form.add("client_id", clientId);
    form.add("client_secret", clientSecret);
    form.add("redirect_uri", redirectUri);
    form.add("grant_type", "authorization_code");

    TokenResponse response = postForm(form);
    return OAuthTokens.of(
        response.access_token,
        response.refresh_token,
        clock.now().plusSeconds(expiresInOrDefault(response.expires_in)),
        grantedScopes(response.scope));
  }

  @Override
  public OAuthTokens refresh(OAuthTokens current) {
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("client_id", clientId);
    form.add("client_secret", clientSecret);
    form.add("refresh_token", current.refreshToken());
    form.add("grant_type", "refresh_token");

    TokenResponse response = postForm(form);
    String refresh = response.refresh_token == null || response.refresh_token.isBlank()
        ? current.refreshToken()
        : response.refresh_token;
    return OAuthTokens.of(
        response.access_token,
        refresh,
        clock.now().plusSeconds(expiresInOrDefault(response.expires_in)));
  }

  private TokenResponse postForm(MultiValueMap<String, String> form) {
    return client.post()
        .uri("/token")
        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
        .body(form)
        .retrieve()
        .body(TokenResponse.class);
  }

  /** Google returns the granted scopes as one space-separated string; absent = not reported. */
  private static Set<String> grantedScopes(String scope) {
    if (scope == null || scope.isBlank()) return null;
    return Arrays.stream(scope.trim().split("\\s+")).collect(Collectors.toSet());
  }

  private static long expiresInOrDefault(Long value) {
    return value == null ? DEFAULT_EXPIRES_IN_SECONDS : value;
  }

  private static void appendParam(StringBuilder qs, String key, String value) {
    if (qs.length() > 0) qs.append('&');
    qs.append(key).append('=').append(URLEncoder.encode(value, StandardCharsets.UTF_8));
  }

  record TokenResponse(
      String access_token, String refresh_token, Long expires_in, String token_type, String scope) {}
}
