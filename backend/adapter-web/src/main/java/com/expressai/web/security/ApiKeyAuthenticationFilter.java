package com.expressai.web.security;

import com.expressai.application.port.out.ApiKeyRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.KeyHasher;
import com.expressai.application.port.out.RateLimitCounter;
import com.expressai.domain.entity.ApiKey;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates public-API requests ({@code /api/v1/**}) by API key: {@code Authorization:
 * Bearer xai_...} (or {@code X-Api-Key}). The SHA-256 hash of the presented key is looked up
 * among non-revoked keys; a hit authenticates the request as the key's bot. A simple per-key
 * daily quota returns 429 when exceeded. Invalid/absent keys are left unauthenticated — the
 * chain's entry point answers 401.
 */
@Component
public final class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

  static final String API_KEY_HEADER = "X-Api-Key";
  private static final String RATE_LIMIT_NAMESPACE = "public-api";

  // ObjectProvider (like InternalApiAuthenticationFilter's) so @WebMvcTest slices that import
  // WebSecurityConfig can construct the filter without the application-layer beans.
  private final ObjectProvider<ApiKeyRepository> apiKeys;
  private final ObjectProvider<KeyHasher> hasher;
  private final ObjectProvider<RateLimitCounter> rateLimit;
  private final ObjectProvider<Clock> clock;
  private final long dailyLimit;

  public ApiKeyAuthenticationFilter(
      ObjectProvider<ApiKeyRepository> apiKeys,
      ObjectProvider<KeyHasher> hasher,
      ObjectProvider<RateLimitCounter> rateLimit,
      ObjectProvider<Clock> clock,
      @Value("${expressai.public-api.daily-request-limit:10000}") long dailyLimit) {
    this.apiKeys = apiKeys;
    this.hasher = hasher;
    this.rateLimit = rateLimit;
    this.clock = clock;
    this.dailyLimit = dailyLimit;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    // The security chain already scopes this filter to /api/v1/**, but @Component filters are
    // also auto-registered in the plain servlet chain — guard so we never run elsewhere.
    return !request.getRequestURI().startsWith("/api/v1/");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request,
      HttpServletResponse response,
      FilterChain filterChain) throws ServletException, IOException {
    String rawKey = extractKey(request);
    ApiKeyRepository repository = apiKeys.getIfAvailable();
    KeyHasher keyHasher = hasher.getIfAvailable();
    RateLimitCounter counter = rateLimit.getIfAvailable();
    Clock time = clock.getIfAvailable();
    if (rawKey == null || repository == null || keyHasher == null || counter == null
        || time == null) {
      filterChain.doFilter(request, response);
      return;
    }
    Optional<ApiKey> keyOpt = repository.findActiveByKeyHash(keyHasher.sha256Hex(rawKey));
    if (keyOpt.isEmpty()) {
      filterChain.doFilter(request, response);
      return;
    }
    ApiKey key = keyOpt.get();
    if (counter.incrementToday(RATE_LIMIT_NAMESPACE, key.id().value()) > dailyLimit) {
      response.setStatus(429);
      response.setContentType(MediaType.APPLICATION_JSON_VALUE);
      response.getWriter().write("{\"error\":\"rate_limit_exceeded\",\"code\":\"rate_limit_exceeded\",\"message\":\"daily request quota exceeded\"}");
      return;
    }
    try {
      // Best-effort usage stamp; a failed write must not fail the request.
      key.recordUsed(time.now());
      repository.save(key);
    } catch (RuntimeException ignored) {
      // last_used_at is cosmetic.
    }
    SecurityContextHolder.getContext()
        .setAuthentication(new ApiKeyAuthentication(key.botId(), key.id()));
    filterChain.doFilter(request, response);
  }

  private static String extractKey(HttpServletRequest request) {
    String authorization = request.getHeader("Authorization");
    if (authorization != null && authorization.startsWith("Bearer ")) {
      String token = authorization.substring("Bearer ".length()).trim();
      if (StringUtils.hasText(token)) {
        return token;
      }
    }
    String headerKey = request.getHeader(API_KEY_HEADER);
    return StringUtils.hasText(headerKey) ? headerKey.trim() : null;
  }
}
