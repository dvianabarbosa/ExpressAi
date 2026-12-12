package com.expressai.web.security;

import com.expressai.domain.id.ApiKeyId;
import com.expressai.domain.id.BotId;
import java.util.List;
import java.util.Objects;
import org.springframework.security.authentication.AbstractAuthenticationToken;

/** Authenticated principal of a public-API request: the bot the presented key belongs to. */
public final class ApiKeyAuthentication extends AbstractAuthenticationToken {

  private final transient BotId botId;
  private final transient ApiKeyId apiKeyId;

  public ApiKeyAuthentication(BotId botId, ApiKeyId apiKeyId) {
    super(List.of());
    this.botId = Objects.requireNonNull(botId, "botId");
    this.apiKeyId = Objects.requireNonNull(apiKeyId, "apiKeyId");
    setAuthenticated(true);
  }

  public BotId botId() {
    return botId;
  }

  public ApiKeyId apiKeyId() {
    return apiKeyId;
  }

  @Override
  public Object getCredentials() {
    return null;
  }

  @Override
  public Object getPrincipal() {
    return botId;
  }
}
