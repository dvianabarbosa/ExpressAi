package com.expressai.web.error;

import java.util.List;

/** Wire-format error envelope returned for any non-2xx response. */
public record ApiError(String error, String message, List<FieldError> details) {

  public static ApiError of(String error, String message) {
    return new ApiError(error, message, List.of());
  }

  public record FieldError(String field, String message) {}
}
