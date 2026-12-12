package com.expressai.application.port.out;

import java.util.Map;

/** Performs the actual HTTP POST of one webhook delivery. Implementations must not throw —
 *  transport failures come back as an unsuccessful {@link Result}. */
public interface WebhookDispatchGateway {

  Result deliver(String url, String body, Map<String, String> headers);

  /** @param statusCode HTTP status when a response was received, null on transport failure. */
  record Result(boolean success, Integer statusCode, String error) {

    public static Result ok(int statusCode) {
      return new Result(true, statusCode, null);
    }

    public static Result httpFailure(int statusCode) {
      return new Result(false, statusCode, "HTTP " + statusCode);
    }

    public static Result transportFailure(String error) {
      return new Result(false, null, error);
    }
  }
}
