package com.expressai.web.error;

import com.expressai.application.port.out.WabaLookupException;
import com.expressai.domain.exception.AssetOwnershipException;
import com.expressai.domain.exception.BotAssetNotFoundException;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.exception.CatalogItemNotFoundException;
import com.expressai.domain.exception.CatalogNotAttachedException;
import com.expressai.domain.exception.CatalogProductNotFoundException;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.exception.EmailAlreadyRegisteredException;
import com.expressai.domain.exception.MessagingWindowClosedException;
import com.expressai.domain.exception.MetaCatalogException;
import com.expressai.domain.exception.WebChatException;
import com.expressai.web.error.ApiError.FieldError;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class RestExceptionHandler {

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiError> onValidation(MethodArgumentNotValidException ex) {
    List<FieldError> details = ex.getBindingResult().getFieldErrors().stream()
        .map(fe -> new FieldError(fe.getField(), defaultMessage(fe.getDefaultMessage())))
        .toList();
    return ResponseEntity.badRequest()
        .body(new ApiError("validation_error", "request validation failed", details));
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<ApiError> onIllegalArgument(IllegalArgumentException ex) {
    return ResponseEntity.badRequest().body(ApiError.of("bad_request", ex.getMessage()));
  }

  @ExceptionHandler(IllegalStateException.class)
  public ResponseEntity<ApiError> onIllegalState(IllegalStateException ex) {
    // Service-layer guards like "bot already has a catalog asset" raise IllegalStateException.
    // 409 Conflict is the right shape: the request is well-formed but conflicts with current state.
    return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError.of("conflict", ex.getMessage()));
  }

  /** An AI call was refused: the account used its platform allowance without an own key, or its
   *  own key is failing (specs spend-cap and ai-provider-keys). The dashboard shows the message
   *  as-is, so it speaks to the owner and points at the AI keys settings. */
  @ExceptionHandler(com.expressai.application.spend.AiSpendRefusedException.class)
  ResponseEntity<ApiError> handleSpendRefused(
      com.expressai.application.spend.AiSpendRefusedException ex) {
    String provider = providerName(ex.provider());
    String message = ex instanceof com.expressai.application.spend.AiKeyUnavailableException
        ? "Your own " + provider + " key is not working. Check it in Settings > Billing > AI keys."
        : "This account has used its free monthly AI allowance. Add your own " + provider
            + " key in Settings > Billing > AI keys to keep using this feature.";
    return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED)
        .body(ApiError.of("spend_cap_reached", message));
  }

  /** The provider refused the key being saved; nothing was stored. */
  @ExceptionHandler(com.expressai.application.spend.AiKeyRejectedException.class)
  ResponseEntity<ApiError> handleAiKeyRejected(
      com.expressai.application.spend.AiKeyRejectedException ex) {
    String why = switch (ex.reason()) {
      case INVALID_KEY -> "it is not a valid key";
      case NO_CREDIT -> "the account has no credit";
      case PERMISSION -> "the key is not allowed to do this";
    };
    return ResponseEntity.badRequest().body(ApiError.of("ai_key_rejected",
        providerName(ex.provider()) + " rejected this key: " + why + "."));
  }

  /** The provider could not be reached to test the key; nothing was stored. */
  @ExceptionHandler(com.expressai.application.spend.AiKeyTestUnavailableException.class)
  ResponseEntity<ApiError> handleAiKeyTestUnavailable(
      com.expressai.application.spend.AiKeyTestUnavailableException ex) {
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(ApiError.of(
        "ai_key_unreachable",
        "Could not reach " + providerName(ex.provider()) + " to test the key. Try again."));
  }

  private static String providerName(com.expressai.domain.enums.AiProvider provider) {
    return switch (provider) {
      case ANTHROPIC -> "Anthropic";
      case OPENAI -> "OpenAI";
      case GEMINI -> "Gemini";
    };
  }

  @ExceptionHandler(BotNotFoundException.class)
  public ResponseEntity<ApiError> onBotNotFound(BotNotFoundException ex) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError.of("not_found", ex.getMessage()));
  }

  @ExceptionHandler(com.expressai.domain.exception.AssistantNotFoundException.class)
  public ResponseEntity<ApiError> onAssistantNotFound(
      com.expressai.domain.exception.AssistantNotFoundException ex) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND)
        .body(ApiError.of("not_found", ex.getMessage()));
  }

  @ExceptionHandler(com.expressai.domain.exception.AssistantConflictException.class)
  public ResponseEntity<ApiError> onAssistantConflict(
      com.expressai.domain.exception.AssistantConflictException ex) {
    return ResponseEntity.status(HttpStatus.CONFLICT)
        .body(ApiError.of(ex.code(), ex.getMessage()));
  }

  @ExceptionHandler(ConversationNotFoundException.class)
  public ResponseEntity<ApiError> onConversationNotFound(ConversationNotFoundException ex) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError.of("not_found", ex.getMessage()));
  }

  @ExceptionHandler(BotOwnershipException.class)
  public ResponseEntity<ApiError> onBotOwnership(BotOwnershipException ex) {
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiError.of("forbidden", ex.getMessage()));
  }

  @ExceptionHandler(CapabilityNotProvisionedException.class)
  public ResponseEntity<ApiError> onCapabilityNotProvisioned(CapabilityNotProvisionedException ex) {
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiError.of("forbidden", ex.getMessage()));
  }

  @ExceptionHandler(BotAssetNotFoundException.class)
  public ResponseEntity<ApiError> onBotAssetNotFound(BotAssetNotFoundException ex) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError.of("not_found", ex.getMessage()));
  }

  @ExceptionHandler(AssetOwnershipException.class)
  public ResponseEntity<ApiError> onAssetOwnership(AssetOwnershipException ex) {
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiError.of("forbidden", ex.getMessage()));
  }

  @ExceptionHandler(CatalogItemNotFoundException.class)
  public ResponseEntity<ApiError> onCatalogItemNotFound(CatalogItemNotFoundException ex) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError.of("not_found", ex.getMessage()));
  }

  @ExceptionHandler(CatalogNotAttachedException.class)
  public ResponseEntity<ApiError> onCatalogNotAttached(CatalogNotAttachedException ex) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError.of("catalog_not_attached", ex.getMessage()));
  }

  @ExceptionHandler(CatalogProductNotFoundException.class)
  public ResponseEntity<ApiError> onCatalogProductNotFound(CatalogProductNotFoundException ex) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError.of("not_found", ex.getMessage()));
  }

  @ExceptionHandler(EmailAlreadyRegisteredException.class)
  public ResponseEntity<ApiError> onDuplicateEmail(EmailAlreadyRegisteredException ex) {
    return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError.of("conflict", ex.getMessage()));
  }

  @ExceptionHandler(MessagingWindowClosedException.class)
  public ResponseEntity<ApiError> onMessagingWindowClosed(MessagingWindowClosedException ex) {
    return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
        .body(ApiError.of("outside_messaging_window", ex.getMessage()));
  }

  @ExceptionHandler(WebChatException.class)
  public ResponseEntity<ApiError> onWebChat(WebChatException ex) {
    return switch (ex.reason()) {
      case NOT_FOUND -> ResponseEntity.status(HttpStatus.NOT_FOUND)
          .body(ApiError.of("not_found", ex.getMessage()));
      case EXPIRED -> ResponseEntity.status(HttpStatus.GONE)
          .body(ApiError.of("session_expired", ex.getMessage()));
      case RATE_LIMITED -> ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
          .body(ApiError.of("rate_limited", ex.getMessage()));
      case UNAVAILABLE -> ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
          .body(ApiError.of("relay_unavailable", ex.getMessage()));
    };
  }

  @ExceptionHandler(MetaCatalogException.class)
  public ResponseEntity<ApiError> onMetaCatalog(MetaCatalogException ex) {
    return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(ApiError.of("meta_error", ex.getMessage()));
  }

  @ExceptionHandler(WabaLookupException.class)
  public ResponseEntity<ApiError> onWabaLookup(WabaLookupException ex) {
    return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(ApiError.of("meta_error", ex.getMessage()));
  }

  @ExceptionHandler(AccessDeniedException.class)
  public ResponseEntity<ApiError> onAccessDenied(AccessDeniedException ex) {
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiError.of("forbidden", ex.getMessage()));
  }

  @ExceptionHandler({BadCredentialsException.class, AuthenticationException.class})
  public ResponseEntity<ApiError> onAuthError(AuthenticationException ex) {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
        .body(ApiError.of("unauthorized", "invalid credentials"));
  }

  @ExceptionHandler(ResponseStatusException.class)
  public ResponseEntity<ApiError> onResponseStatus(ResponseStatusException ex) {
    HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
    String code = status.name().toLowerCase().replace(' ', '_');
    String message = ex.getReason() == null ? status.getReasonPhrase() : ex.getReason();
    return ResponseEntity.status(status).body(ApiError.of(code, message));
  }

  private static String defaultMessage(String s) {
    return s == null ? "invalid value" : s;
  }
}
