package com.expressai.web.publicapi;

import com.expressai.application.port.in.PublicApiQueryUseCase;
import com.expressai.web.security.ApiKeyAuthentication;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/products")
public class PublicProductsController {

  private final PublicApiQueryUseCase queries;

  public PublicProductsController(PublicApiQueryUseCase queries) {
    this.queries = queries;
  }

  @GetMapping
  public Map<String, Object> list(
      ApiKeyAuthentication auth,
      @RequestParam(required = false) Integer offset,
      @RequestParam(required = false) Integer limit) {
    return PublicApiPages.envelope(queries.listProducts(
        auth.botId(), PublicApiPages.clampOffset(offset), PublicApiPages.clampLimit(limit)));
  }
}
