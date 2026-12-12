package com.expressai.domain.enums;

/** Kind of media attached to a {@link com.expressai.domain.entity.Message}. Mirrors the WhatsApp
 *  Cloud API message types we exchange as attachments: photos ride as {@code image}, everything
 *  else (PDFs, spreadsheets, …) as {@code document}. */
public enum MessageMediaType {
  IMAGE,
  DOCUMENT
}
