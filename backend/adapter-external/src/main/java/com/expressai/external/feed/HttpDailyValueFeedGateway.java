package com.expressai.external.feed;

import com.expressai.application.port.out.DailyValueFeedGateway;
import java.net.InetAddress;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Fetches today's value from an owner-controlled endpoint via plain HTTP GET. Used to resolve a
 * {@code {{feed}}} template variable. Returns the trimmed body (capped), or empty on any failure.
 *
 * <p>SSRF guard: only http/https, and the host must not resolve to a loopback / private / link-local
 * / multicast address (blocks localhost, RFC-1918, and the cloud metadata IP). Note this is a
 * best-effort check resolved at request time; it does not defend against DNS rebinding — acceptable
 * for a semi-trusted, owner-configured URL, but worth hardening (pin the resolved IP) later.
 */
@Component
public class HttpDailyValueFeedGateway implements DailyValueFeedGateway {

  private static final Logger log = LoggerFactory.getLogger(HttpDailyValueFeedGateway.class);
  private static final int MAX_LENGTH = 1024;

  private final RestClient client;

  public HttpDailyValueFeedGateway(RestClient.Builder builder) {
    SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
    rf.setConnectTimeout((int) Duration.ofSeconds(5).toMillis());
    rf.setReadTimeout((int) Duration.ofSeconds(5).toMillis());
    this.client = builder.requestFactory(rf).build();
  }

  @Override
  public Optional<String> fetchTodayValue(String url) {
    if (url == null || url.isBlank() || !isAllowed(url)) {
      if (url != null && !url.isBlank()) {
        log.warn("[daily-feed] rejected URL (scheme/host not allowed): {}", url);
      }
      return Optional.empty();
    }
    try {
      String body = client.get().uri(URI.create(url.trim())).retrieve().body(String.class);
      if (body == null || body.isBlank()) {
        return Optional.empty();
      }
      String value = body.trim();
      return Optional.of(value.length() > MAX_LENGTH ? value.substring(0, MAX_LENGTH) : value);
    } catch (RuntimeException ex) {
      log.warn("[daily-feed] fetch failed for {}: {}", url, ex.toString());
      return Optional.empty();
    }
  }

  static boolean isAllowed(String url) {
    try {
      URI uri = URI.create(url.trim());
      String scheme = uri.getScheme();
      if (scheme == null
          || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
        return false;
      }
      String host = uri.getHost();
      if (host == null || host.isBlank()) {
        return false;
      }
      for (InetAddress addr : InetAddress.getAllByName(host)) {
        if (addr.isLoopbackAddress()
            || addr.isAnyLocalAddress()
            || addr.isLinkLocalAddress()
            || addr.isSiteLocalAddress()
            || addr.isMulticastAddress()) {
          return false;
        }
      }
      return true;
    } catch (Exception ex) {
      return false;
    }
  }
}
