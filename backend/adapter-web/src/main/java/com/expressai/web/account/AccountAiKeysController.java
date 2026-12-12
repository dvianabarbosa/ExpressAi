package com.expressai.web.account;

import com.expressai.application.port.in.ManageAiKeysUseCase;
import com.expressai.application.port.in.ManageAiKeysUseCase.AiKeyView;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.CurrentUser;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Locale;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;

/**
 * The account's own AI provider keys (spec ai-provider-keys), scoped to the authenticated owner:
 *
 * <ul>
 *   <li>{@code GET /api/account/ai-keys} — each provider's status and last four characters.
 *   <li>{@code PUT /api/account/ai-keys/{provider}} — test the key, then save it.
 *   <li>{@code DELETE /api/account/ai-keys/{provider}} — remove it.
 * </ul>
 *
 * No response ever carries a key.
 */
@RestController
@RequestMapping("/api/account/ai-keys")
public class AccountAiKeysController {

  private final ManageAiKeysUseCase keys;

  public AccountAiKeysController(ManageAiKeysUseCase keys) {
    this.keys = keys;
  }

  @GetMapping
  public ResponseEntity<List<AiKeyView>> list(@CurrentUser UserId userId) {
    return ResponseEntity.ok(keys.list(userId));
  }

  @PutMapping("/{provider}")
  public ResponseEntity<AiKeyView> save(
      @CurrentUser UserId userId,
      @PathVariable String provider,
      @Valid @RequestBody SaveKeyRequest request) {
    return ResponseEntity.ok(keys.save(userId, provider(provider), request.apiKey()));
  }

  @DeleteMapping("/{provider}")
  public ResponseEntity<Void> remove(@CurrentUser UserId userId, @PathVariable String provider) {
    keys.remove(userId, provider(provider));
    return ResponseEntity.noContent().build();
  }

  private static AiProvider provider(String raw) {
    try {
      return AiProvider.valueOf(raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("unknown AI provider: " + raw);
    }
  }

  public record SaveKeyRequest(@NotBlank @Size(max = 512) String apiKey) {}
}
