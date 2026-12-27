package com.expressai.domain.valuetype;

import java.util.Objects;

/**
 * A conversation counterpart's channel-scoped id. Historically WhatsApp-only (hence the name):
 * a JID as delivered by webhooks. Instagram threads reuse the same slot with an internal-only
 * synthetic suffix, so the {@code (bot_id, whatsapp_jid)} uniqueness and lookups keep holding
 * across channels.
 *
 * <p>Format examples:
 * <ul>
 *   <li>Individual: {@code 5511999999999@s.whatsapp.net}</li>
 *   <li>Group:      {@code 120363012345678901@g.us}</li>
 *   <li>Instagram:  {@code 17841400000000000@instagram} (the counterpart's IGSID — an opaque
 *       Instagram-scoped id, not a phone number)</li>
 *   <li>Web:        {@code 0b6f3c1e-…@web} (a web chat relay session id — a website visitor has
 *       no phone number)</li>
 *   <li>Dashboard:  {@code <botId>@dashboard} (the owner's own thread with their assistant)</li>
 * </ul>
 */
public final class WhatsappJid {

  private static final String INDIVIDUAL_SUFFIX = "@s.whatsapp.net";
  private static final String GROUP_SUFFIX = "@g.us";
  private static final String INSTAGRAM_SUFFIX = "@instagram";
  private static final String WEB_SUFFIX = "@web";
  private static final String MANAGER_SUFFIX = "@manager";
  private static final String DASHBOARD_SUFFIX = "@dashboard";

  private final String value;

  private WhatsappJid(String value) {
    this.value = value;
  }

  public static WhatsappJid of(String raw) {
    if (raw == null) {
      throw new IllegalArgumentException("jid must not be null");
    }
    String trimmed = raw.trim();
    if (trimmed.isEmpty()) {
      throw new IllegalArgumentException("jid must not be blank");
    }
    if (trimmed.endsWith(MANAGER_SUFFIX)) {
      return ofManager(trimmed.substring(0, trimmed.length() - MANAGER_SUFFIX.length()));
    }
    if (!trimmed.endsWith(INDIVIDUAL_SUFFIX)
        && !trimmed.endsWith(GROUP_SUFFIX)
        && !trimmed.endsWith(INSTAGRAM_SUFFIX)
        && !trimmed.endsWith(WEB_SUFFIX)
        && !trimmed.endsWith(DASHBOARD_SUFFIX)) {
      throw new IllegalArgumentException("jid has unsupported suffix: \"" + raw + "\"");
    }
    return new WhatsappJid(trimmed);
  }

  /** Builds the synthetic jid for an Instagram counterpart from their Instagram-scoped id. */
  public static WhatsappJid ofInstagram(String igsid) {
    if (igsid == null || igsid.isBlank()) {
      throw new IllegalArgumentException("igsid must not be blank");
    }
    String trimmed = igsid.trim();
    if (trimmed.contains("@")) {
      throw new IllegalArgumentException("igsid must be a bare id: \"" + igsid + "\"");
    }
    return new WhatsappJid(trimmed + INSTAGRAM_SUFFIX);
  }

  /** Builds the synthetic jid of a website visitor from their web chat session id. */
  public static WhatsappJid ofWeb(String sessionId) {
    if (sessionId == null || sessionId.isBlank()) {
      throw new IllegalArgumentException("web chat session id must not be blank");
    }
    String trimmed = sessionId.trim();
    if (trimmed.contains("@")) {
      throw new IllegalArgumentException("web chat session id must be a bare id: \"" + sessionId + "\"");
    }
    return new WhatsappJid(trimmed + WEB_SUFFIX);
  }

  /** The synthetic jid of an assistant's dashboard owner thread: one per bot. */
  public static WhatsappJid ofDashboard(String botId) {
    if (botId == null || botId.isBlank() || botId.contains("@")) {
      throw new IllegalArgumentException("bot id must be a bare id: \"" + botId + "\"");
    }
    return new WhatsappJid(botId.trim() + DASHBOARD_SUFFIX);
  }

  public boolean isDashboard() {
    return value.endsWith(DASHBOARD_SUFFIX);
  }

  public String value() {
    return value;
  }

  public boolean isGroup() {
    return value.endsWith(GROUP_SUFFIX);
  }

  public boolean isInstagram() {
    return value.endsWith(INSTAGRAM_SUFFIX);
  }

  public boolean isWeb() {
    return value.endsWith(WEB_SUFFIX);
  }

  /** The web chat session id of a website visitor. */
  public String webSessionId() {
    if (!isWeb()) {
      throw new IllegalStateException("not a web jid: " + value);
    }
    return value.substring(0, value.length() - WEB_SUFFIX.length());
  }

  /** The bare Instagram-scoped id of an Instagram counterpart (the send-API recipient id). */
  public String instagramScopedId() {
    if (!isInstagram()) {
      throw new IllegalStateException("not an instagram jid: " + value);
    }
    return value.substring(0, value.length() - INSTAGRAM_SUFFIX.length());
  }

  /**
   * @throws IllegalStateException for group, Instagram, web and dashboard JIDs (no individual
   *     phone number)
   */
  public E164Phone toE164() {
    if (isManager()) throw new IllegalStateException("manager jid is synthetic");
    if (isGroup()) {
      throw new IllegalStateException("group jid has no E.164 representation: " + value);
    }
    if (isInstagram()) {
      throw new IllegalStateException("instagram jid has no E.164 representation: " + value);
    }
    if (isWeb()) {
      throw new IllegalStateException("web jid has no E.164 representation: " + value);
    }
    if (isDashboard()) {
      throw new IllegalStateException("dashboard jid has no E.164 representation: " + value);
    }
    String digits = value.substring(0, value.length() - INDIVIDUAL_SUFFIX.length());
    return E164Phone.of("+" + digits);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (!(o instanceof WhatsappJid other)) return false;
    return value.equals(other.value);
  }

  @Override
  public int hashCode() {
    return Objects.hash(value);
  }

  @Override
  public String toString() {
    return value;
  }

  public static WhatsappJid ofManager(String digits) {
    if (digits == null || !digits.matches("[1-9][0-9]{1,14}")) {
      throw new IllegalArgumentException("invalid manager sender");
    }
    return new WhatsappJid(digits + MANAGER_SUFFIX);
  }

  public boolean isManager() {
    return value.endsWith(MANAGER_SUFFIX);
  }
}
