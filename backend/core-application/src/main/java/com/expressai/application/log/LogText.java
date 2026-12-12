package com.expressai.application.log;

/** Bounding and sanitizing helpers for strings written to application logs. */
public final class LogText {

  public static final int DEFAULT_MAX_CHARS = 300;

  private LogText() {}

  /**
   * Truncates {@code text} to {@value #DEFAULT_MAX_CHARS} characters, appending {@code …(+N)} with the
   * count of omitted characters when exceeded. Returns null as-is.
   */
  public static String bounded(String text) {
    return bounded(text, DEFAULT_MAX_CHARS);
  }

  public static String bounded(String text, int maxChars) {
    if (text == null) {
      return null;
    }
    if (text.length() <= maxChars) {
      return text;
    }
    int excess = text.length() - maxChars;
    return text.substring(0, maxChars) + "…(+" + excess + ")";
  }
}
