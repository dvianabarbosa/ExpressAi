package com.expressai.web.publicapi;

import com.expressai.application.port.in.PublicApiQueryUseCase;
import com.expressai.web.security.ApiKeyAuthentication;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orders")
public class PublicOrdersController {

  private final PublicApiQueryUseCase queries;

  public PublicOrdersController(PublicApiQueryUseCase queries) {
    this.queries = queries;
  }

  @GetMapping
  public Map<String, Object> list(
      ApiKeyAuthentication auth,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) Integer offset,
      @RequestParam(required = false) Integer limit) {
    return PublicApiPages.envelope(queries.listOrders(
        auth.botId(), status, PublicApiPages.clampOffset(offset),
        PublicApiPages.clampLimit(limit)));
  }
}
