package com.expressai.application.port.out;

import java.util.Optional;

/**
 * Outbound port for fetching "today's value" from an owner-controlled endpoint, used to resolve a
 * {@code {{feed}}} template variable at send time. The implementation performs a plain HTTP GET and
 * returns the trimmed response body as text.
 *
 * <p>Returns {@link Optional#empty()} on any failure (unreachable, non-2xx, blank body, or a URL
 * rejected by the SSRF guard) — callers treat an empty result as "skip this send" rather than
 * sending a stale or empty value.
 */
public interface DailyValueFeedGateway {

  Optional<String> fetchTodayValue(String url);
}
