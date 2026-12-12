package com.expressai.web.publicapi;

import com.expressai.domain.exception.TemplateMessageException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** The template endpoint's contract error body is {@code {"code","message"}}, unlike the rest of
 *  the API's {@code {"error","message"}}; scoped to this controller only. Auth failures (401),
 *  capability (403) and quota (429) keep their existing handlers/filters. */
@RestControllerAdvice(assignableTypes = PublicTemplateMessagesController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TemplateMessagesExceptionHandler {

  @ExceptionHandler(TemplateMessageException.class)
  ResponseEntity<Map<String, String>> templateError(TemplateMessageException ex) {
    return ResponseEntity.status(ex.code().status()).body(body(ex.code().wire(), ex.getMessage()));
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<Map<String, String>> unreadable(HttpMessageNotReadableException ex) {
    return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
        .body(body("invalid_params", "request body must be valid JSON"));
  }

  private static Map<String, String> body(String code, String message) {
    Map<String, String> body = new LinkedHashMap<>();
    body.put("code", code);
    body.put("message", message);
    return body;
  }
}
