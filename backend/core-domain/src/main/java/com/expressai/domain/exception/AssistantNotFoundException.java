package com.expressai.domain.exception;

/** A proposal, knowledge entry or conversation that does not exist for this assistant. */
public class AssistantNotFoundException extends RuntimeException {
  public AssistantNotFoundException(String message) {
    super(message);
  }
}
