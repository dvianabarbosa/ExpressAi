package com.expressai.domain.exception;

import com.expressai.domain.valuetype.Email;

/** Thrown by signup when the email already has a credentials-based account. */
public final class EmailAlreadyRegisteredException extends RuntimeException {

  private final Email email;

  public EmailAlreadyRegisteredException(Email email) {
    super("An account with this email already exists.");
    this.email = email;
  }

  public Email email() {
    return email;
  }
}
