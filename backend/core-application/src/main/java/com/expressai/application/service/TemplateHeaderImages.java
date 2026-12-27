package com.expressai.application.service;

import java.util.Locale;
import java.util.Map;

/** Shared rules for template header images: the formats Meta accepts for an IMAGE header
 *  (JPEG/PNG), the 5 MB WhatsApp image ceiling, and the storage-key naming that lets the
 *  create/edit/send paths recover the mime type from the key alone (the upload and the template
 *  create are separate HTTP requests, so the key is the only thing that travels between them). */
final class TemplateHeaderImages {

  private TemplateHeaderImages() {}

  static final long MAX_BYTES = 5L * 1024 * 1024;

  private static final Map<String, String> EXTENSION_BY_MIME = Map.of(
      "image/jpeg", "jpg",
      "image/png", "png");

  static String extensionFor(String mimeType) {
    String ext = mimeType == null
        ? null
        : EXTENSION_BY_MIME.get(mimeType.toLowerCase(Locale.ROOT).trim());
    if (ext == null) {
      throw new IllegalArgumentException(
          "template header images must be JPEG or PNG (got " + mimeType + ")");
    }
    return ext;
  }

  static String mimeFromKey(String storageKey) {
    String lower = storageKey.toLowerCase(Locale.ROOT);
    if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
      return "image/jpeg";
    }
    if (lower.endsWith(".png")) {
      return "image/png";
    }
    throw new IllegalArgumentException("unrecognized header image key: " + storageKey);
  }

  /** The per-bot storage folder for header images (under the documents bucket's key prefix). */
  static String folderFor(String botId) {
    return botId + "/template-headers";
  }

  /** The key travels through the browser, so it is only accepted for the bot it was staged for. */
  static boolean belongsTo(String botId, String storageKey) {
    int slash = storageKey.lastIndexOf('/');
    if (slash < 0 || storageKey.contains("..")) return false;
    String folder = storageKey.substring(0, slash);
    return folder.equals(folderFor(botId)) || folder.endsWith("/" + folderFor(botId));
  }

  static void requireOwn(String botId, String storageKey) {
    if (!belongsTo(botId, storageKey)) {
      throw new IllegalArgumentException("unknown header image: upload it again");
    }
  }
}
