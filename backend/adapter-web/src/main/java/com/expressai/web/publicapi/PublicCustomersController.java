package com.expressai.web.publicapi;

import com.expressai.application.port.in.PublicApiQueryUseCase;
import com.expressai.domain.id.ConversationId;
import com.expressai.web.security.ApiKeyAuthentication;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customers")
public class PublicCustomersController {

  private final PublicApiQueryUseCase queries;

  public PublicCustomersController(PublicApiQueryUseCase queries) {
    this.queries = queries;
  }

  @GetMapping
  public Map<String, Object> list(
      ApiKeyAuthentication auth,
      @RequestParam(required = false) Integer offset,
      @RequestParam(required = false) Integer limit) {
    return PublicApiPages.envelope(queries.listCustomers(
        auth.botId(), PublicApiPages.clampOffset(offset), PublicApiPages.clampLimit(limit)));
  }

  @GetMapping("/{id}")
  public ResponseEntity<Map<String, Object>> get(
      ApiKeyAuthentication auth, @PathVariable String id) {
    return queries.getCustomer(auth.botId(), ConversationId.of(id))
        .map(ResponseEntity::ok)
        .orElseGet(() -> ResponseEntity.notFound().build());
  }
}
