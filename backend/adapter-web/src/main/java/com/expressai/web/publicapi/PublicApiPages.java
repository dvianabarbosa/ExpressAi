package com.expressai.web.publicapi;

import com.expressai.application.port.in.PublicApiQueryUseCase.Page;
import java.util.LinkedHashMap;
import java.util.Map;

/** Shared wire helpers for the public API controllers. */
final class PublicApiPages {

  static final int DEFAULT_LIMIT = 50;
  static final int MAX_LIMIT = 200;

  private PublicApiPages() {}

  static int clampLimit(Integer limit) {
    if (limit == null || limit < 1) {
      return DEFAULT_LIMIT;
    }
    return Math.min(limit, MAX_LIMIT);
  }

  static int clampOffset(Integer offset) {
    return offset == null || offset < 0 ? 0 : offset;
  }

  static Map<String, Object> envelope(Page page) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("data", page.data());
    body.put("has_more", page.hasMore());
    body.put("offset", page.offset());
    body.put("limit", page.limit());
    return body;
  }
}
