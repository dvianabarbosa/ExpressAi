package com.expressai.domain.exception;

/** A well-formed request that the current state refuses; {@link #code()} says why. */
public class AssistantConflictException extends RuntimeException {

  private final String code;

  public AssistantConflictException(String code, String message) {
    super(message);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
