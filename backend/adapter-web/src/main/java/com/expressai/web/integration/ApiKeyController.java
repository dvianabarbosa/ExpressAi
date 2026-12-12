package com.expressai.web.integration;

import com.expressai.application.port.in.ManageApiKeysUseCase;
import com.expressai.domain.entity.ApiKey;
import com.expressai.domain.id.ApiKeyId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.CurrentUser;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Owner-facing API-key management behind the dashboard Integrations tab. The raw key appears
 *  only in the create response; list responses carry prefix + last4 for recognition. */
@RestController
@RequestMapping("/api/bots/{id}/api-keys")
public class ApiKeyController {

  private final ManageApiKeysUseCase apiKeys;

  public ApiKeyController(ManageApiKeysUseCase apiKeys) {
    this.apiKeys = apiKeys;
  }

  @GetMapping
  public List<ApiKeyResponse> list(@CurrentUser UserId userId, @PathVariable("id") String id) {
    return apiKeys.list(userId, BotId.of(id)).stream()
        .map(key -> ApiKeyResponse.from(key, null))
        .toList();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public ApiKeyResponse create(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @Valid @RequestBody CreateRequest request) {
    ManageApiKeysUseCase.Created created = apiKeys.create(userId, BotId.of(id), request.name());
    return ApiKeyResponse.from(created.key(), created.rawKey());
  }

  @DeleteMapping("/{keyId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void revoke(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("keyId") String keyId) {
    apiKeys.revoke(userId, BotId.of(id), ApiKeyId.of(keyId));
  }

  record CreateRequest(@NotBlank @Size(max = 128) String name) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record ApiKeyResponse(
      String id,
      String name,
      String keyPrefix,
      String last4,
      String createdAt,
      String lastUsedAt,
      String revokedAt,
      String key) {

    static ApiKeyResponse from(ApiKey apiKey, String rawKey) {
      return new ApiKeyResponse(
          apiKey.id().value(),
          apiKey.name(),
          apiKey.keyPrefix(),
          apiKey.last4(),
          apiKey.createdAt().toString(),
          apiKey.lastUsedAt().map(Object::toString).orElse(null),
          apiKey.revokedAt().map(Object::toString).orElse(null),
          rawKey);
    }
  }
}
