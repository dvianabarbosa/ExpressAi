package com.expressai.external.email;

/** Guards shared by the platform mail senders. */
final class PlatformMail {

  private PlatformMail() {}

  /** The platform sender address ({@code MAIL_FROM}); mail is off while it is unset. */
  static String requireFrom(String from) {
    if (from == null || from.isBlank()) {
      throw new IllegalStateException("MAIL_FROM is not set: platform email is disabled");
    }
    return from;
  }
}
