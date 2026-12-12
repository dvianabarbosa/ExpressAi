package com.expressai.external.instagram;

import com.expressai.application.port.out.InstagramOAuthClient;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** Business Login for Instagram: authorization-code exchange on {@code api.instagram.com},
 *  long-lived token exchange/refresh and profile lookup on {@code graph.instagram.com}. Uses the
 *  Instagram App credentials — the "Instagram" product of the Meta app, NOT the Meta app id. */
@Component
public class GraphInstagramOAuthClient implements InstagramOAuthClient {

  private final RestClient oauthClient;
  private final RestClient graphClient;
  private final String appId;
  private final String appSecret;
  private final String apiVersion;

  public GraphInstagramOAuthClient(
      RestClient instagramOauthRestClient,
      RestClient instagramGraphRestClient,
      @Value("${expressai.instagram.app-id:}") String appId,
      @Value("${expressai.instagram.app-secret:}") String appSecret,
      @Value("${expressai.instagram.api-version:v23.0}") String apiVersion) {
    this.oauthClient = instagramOauthRestClient;
    this.graphClient = instagramGraphRestClient;
    this.appId = appId;
    this.appSecret = appSecret;
    this.apiVersion = apiVersion;
  }

  @Override
  public ShortLivedToken exchangeCode(String code, String redirectUri) {
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("client_id", appId);
    form.add("client_secret", appSecret);
    form.add("grant_type", "authorization_code");
    form.add("redirect_uri", redirectUri);
    form.add("code", code);
    ShortTokenResponse response = oauthClient.post()
        .uri("/oauth/access_token")
        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
        .body(form)
        .retrieve()
        .body(ShortTokenResponse.class);
    // Meta has shipped both shapes: fields at the top level and wrapped in data[0].
    ShortTokenResponse token =
        (response != null && response.access_token == null
            && response.data != null && !response.data.isEmpty())
            ? response.data.get(0) : response;
    if (token == null || token.access_token == null) {
      throw new IllegalStateException("instagram code exchange returned no access token");
    }
    Long expiresIn = token.expires_in != null && token.expires_in > 0 ? token.expires_in : null;
    return new ShortLivedToken(token.access_token, token.user_id, expiresIn);
  }

  @Override
  public LongLivedToken exchangeForLongLived(String shortLivedToken) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("grant_type", "ig_exchange_token");
    params.put("client_secret", appSecret);
    params.put("access_token", shortLivedToken);
    return longLivedRequest("/access_token", params, "exchange");
  }

  @Override
  public LongLivedToken refresh(String longLivedToken) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("grant_type", "ig_refresh_token");
    params.put("access_token", longLivedToken);
    return longLivedRequest("/refresh_access_token", params, "refresh");
  }

  /** The docs specify GET for both token endpoints, but Meta rejects GET for Instagram-Login
   *  tokens with 400 "Unsupported request - method type: get" (observed 2026-07-10) — so we fall
   *  back to a form-encoded POST, and when Meta refuses that too the token is simply not
   *  exchangeable (Business Login already issued a long-lived one): signalled with
   *  {@link TokenNotExchangeableException} so the caller can keep the token as-is. */
  private LongLivedToken longLivedRequest(
      String path, Map<String, String> params, String operation) {
    try {
      LongTokenResponse response = graphClient.get()
          .uri(uri -> {
            var builder = uri.path(path);
            params.forEach(builder::queryParam);
            return builder.build();
          })
          .retrieve()
          .body(LongTokenResponse.class);
      return toLongLived(response, operation);
    } catch (HttpClientErrorException.BadRequest e) {
      String body = e.getResponseBodyAsString();
      if (body == null || !body.contains("method type")) {
        throw e;
      }
      try {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        params.forEach(form::add);
        LongTokenResponse response = graphClient.post()
            .uri(path)
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .body(LongTokenResponse.class);
        return toLongLived(response, operation);
      } catch (HttpClientErrorException.BadRequest postError) {
        String postBody = postError.getResponseBodyAsString();
        if (postBody != null && postBody.contains("method type")) {
          throw new TokenNotExchangeableException(
              "instagram token " + operation + " unsupported for this token");
        }
        throw postError;
      }
    }
  }

  @Override
  public Profile fetchMe(String accessToken) {
    // Meta rejects some field selections with 400 code 100 "Unsupported request" depending on
    // the token/account (observed 2026-07-10) — walk down to ever-simpler selections.
    HttpClientErrorException lastError = null;
    for (String fields : new String[] {"user_id,username", "id,username", "username"}) {
      try {
        MeResponse response = graphClient.get()
            .uri("/{version}/me?fields={fields}", apiVersion, fields)
            .header("Authorization", "Bearer " + accessToken)
            .retrieve()
            .body(MeResponse.class);
        if (response == null || (response.user_id == null && response.id == null
            && response.username == null)) {
          throw new IllegalStateException("instagram /me returned no profile data");
        }
        String userId = response.user_id != null ? response.user_id : response.id;
        return new Profile(userId, response.username);
      } catch (HttpClientErrorException e) {
        lastError = e;
      }
    }
    throw lastError;
  }

  private static LongLivedToken toLongLived(LongTokenResponse response, String operation) {
    if (response == null || response.access_token == null) {
      throw new IllegalStateException("instagram token " + operation + " returned no access token");
    }
    return new LongLivedToken(response.access_token, response.expires_in);
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class ShortTokenResponse {
    public String access_token;
    public String user_id;
    public Long expires_in;
    public List<ShortTokenResponse> data;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class LongTokenResponse {
    public String access_token;
    public long expires_in;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class MeResponse {
    public String id;
    public String user_id;
    public String username;
  }
}
