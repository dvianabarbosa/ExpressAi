package com.expressai.domain.automation;

/** The data type of a configuration field, driving how the dashboard renders and validates its
 *  input. {@link #TIMEZONE} is a string constrained to an IANA zone id; kept distinct from
 *  {@link #STRING} so the UI can offer a zone picker. {@link #TEMPLATE} is a string naming one
 *  of the bot's Meta-approved WhatsApp templates — distinct from {@link #STRING} so the UI can
 *  offer a picker of the approved templates instead of a free-text input. {@link #DATE} is a
 *  calendar day in ISO-8601 {@code yyyy-MM-dd} format. */
public enum ConfigFieldType {
  BOOLEAN,
  INTEGER,
  STRING,
  TIMEZONE,
  TEMPLATE,
  /** A calendar day, wire-encoded ISO-8601 {@code yyyy-MM-dd}; the UI renders a date picker. */
  DATE;
}
