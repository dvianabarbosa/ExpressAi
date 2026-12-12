package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.valuetype.E164Phone;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** One entry of a bot's contact directory (spec 2026-09-09-muted-contacts). Immutable; the
 *  {@code with*} methods return the updated copy. {@code muted = true} is what changes the
 *  bot's behaviour: the ingest guard pauses that number's thread before any automated path
 *  runs. {@code source} records where the row came from so the phone sync can refresh names
 *  and delete its own rows without touching what the owner typed by hand. */
public record BotContact(
    BotId botId,
    E164Phone phone,
    String name,
    Source source,
    boolean muted,
    Instant createdAt,
    Instant updatedAt) {

  public enum Source { MANUAL, PHONE }

  /** Same cap as {@code conversations.contact_name} (191 code points). */
  public static final int NAME_MAX_LENGTH = 191;

  /** Per-bot ceiling, enforced on manual add and on sync. */
  public static final int MAX_PER_BOT = 2000;

  public BotContact {
    Objects.requireNonNull(botId, "botId");
    Objects.requireNonNull(phone, "phone");
    Objects.requireNonNull(source, "source");
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(updatedAt, "updatedAt");
    name = normalizeName(name);
  }

  public static BotContact create(
      BotId botId, E164Phone phone, String rawName, Source source, boolean muted, Instant now) {
    return new BotContact(botId, phone, rawName, source, muted, now, now);
  }

  public BotContact withMuted(boolean newMuted, Instant now) {
    return new BotContact(botId, phone, name, source, newMuted, createdAt, now);
  }

  public BotContact withName(String rawName, Instant now) {
    return new BotContact(botId, phone, rawName, source, muted, createdAt, now);
  }

  public Optional<String> nameOptional() {
    return Optional.ofNullable(name);
  }

  /** Owner- or phone-authored text that is rendered into the dashboard and, via the thread
   *  label, into alert digests: whitespace runs collapse to one space, ISO control code points
   *  are dropped, trimmed, capped by CODE POINTS so an emoji is never cut in half. Null when
   *  nothing is left. Mirrors {@code Conversation.normalizeContactName}. */
  public static String normalizeName(String raw) {
    if (raw == null) return null;
    String collapsed = raw.replaceAll("\\s+", " ");
    StringBuilder sb = new StringBuilder(collapsed.length());
    collapsed.codePoints()
        .filter(cp -> cp == ' ' || !Character.isISOControl(cp))
        .forEach(sb::appendCodePoint);
    String trimmed = sb.toString().trim();
    if (trimmed.isEmpty()) return null;
    return trimmed.codePointCount(0, trimmed.length()) > NAME_MAX_LENGTH
        ? trimmed.substring(0, trimmed.offsetByCodePoints(0, NAME_MAX_LENGTH))
        : trimmed;
  }
}
