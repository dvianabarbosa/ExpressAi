package com.expressai.domain.entity;

import com.expressai.domain.enums.PaidBy;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.VoiceCallId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** A single phone call the voice agent answered, recorded after the call ends. This is the
 *  only durable trace a call ever happened — {@code direction}/{@code outcome} are free-form
 *  (e.g. "INBOUND"/"COMPLETED", "INBOUND"/"NO_ANSWER") since the voice-call product is still
 *  inbound-only and outcomes may grow without a domain-level enum to keep in lockstep with the
 *  telephony side. No audio is ever stored: {@code transcript} is plain text only, which keeps
 *  call-recording consent entirely out of scope.
 *
 *  <p>{@code externalCallId} is the telephony side's own call id (a LiveKit {@code SCL_...} id)
 *  and is unique per row — it is how {@code RecordVoiceCallService} recognises a retried
 *  write-back from the voice agent (a network client retrying a call it already recorded) and
 *  turns it into a no-op instead of a duplicate row and a duplicate customer-visible bubble. */
public final class VoiceCall {

  private final VoiceCallId id;
  private final BotId botId;
  private final ConversationId conversationId;
  private final String externalCallId;
  private final String direction;
  private final String outcome;
  private final Instant startedAt;
  private final Instant endedAt;
  private final int durationSeconds;
  private final String transcript;
  private final String summary;
  private final Instant createdAt;
  private final PaidBy paidBy;

  private VoiceCall(
      VoiceCallId id,
      BotId botId,
      ConversationId conversationId,
      String externalCallId,
      String direction,
      String outcome,
      Instant startedAt,
      Instant endedAt,
      int durationSeconds,
      String transcript,
      String summary,
      Instant createdAt,
      PaidBy paidBy) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
    this.externalCallId = requireNonBlank(externalCallId, "externalCallId");
    this.direction = requireNonBlank(direction, "direction");
    this.outcome = requireNonBlank(outcome, "outcome");
    this.startedAt = Objects.requireNonNull(startedAt, "startedAt");
    // Untrusted external input (the telephony write-back) could otherwise assert a call that
    // ended before it started, which would corrupt anything ordering or duration-deriving off
    // these two instants.
    if (endedAt != null && endedAt.isBefore(startedAt)) {
      throw new IllegalArgumentException("endedAt must not be before startedAt");
    }
    this.endedAt = endedAt;
    if (durationSeconds < 0) {
      throw new IllegalArgumentException("durationSeconds must not be negative");
    }
    this.durationSeconds = durationSeconds;
    this.transcript = blankToNull(transcript);
    this.summary = blankToNull(summary);
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.paidBy = paidBy == null ? PaidBy.PLATFORM : paidBy;
  }

  /** Records a call that just finished. {@code now} is the record's own creation time (when the
   *  voice agent's write-back call reached us), independent of {@code startedAt}/{@code endedAt}
   *  which describe when the call itself happened. */
  public static VoiceCall record(
      VoiceCallId id,
      BotId botId,
      ConversationId conversationId,
      String externalCallId,
      String direction,
      String outcome,
      Instant startedAt,
      Instant endedAt,
      int durationSeconds,
      String transcript,
      String summary,
      Instant now) {
    return record(id, botId, conversationId, externalCallId, direction, outcome, startedAt,
        endedAt, durationSeconds, transcript, summary, now, PaidBy.PLATFORM);
  }

  /** As above, with who paid for the call's OpenAI models: the owner when the call ran on their
   *  own key, the platform otherwise (spec ai-provider-keys). A null defaults to the platform. */
  public static VoiceCall record(
      VoiceCallId id,
      BotId botId,
      ConversationId conversationId,
      String externalCallId,
      String direction,
      String outcome,
      Instant startedAt,
      Instant endedAt,
      int durationSeconds,
      String transcript,
      String summary,
      Instant now,
      PaidBy paidBy) {
    return new VoiceCall(id, botId, conversationId, externalCallId, direction, outcome, startedAt,
        endedAt, durationSeconds, transcript, summary, now, paidBy);
  }

  /** Repository-only factory used when rebuilding a persisted row. */
  public static VoiceCall rehydrate(
      VoiceCallId id,
      BotId botId,
      ConversationId conversationId,
      String externalCallId,
      String direction,
      String outcome,
      Instant startedAt,
      Instant endedAt,
      int durationSeconds,
      String transcript,
      String summary,
      Instant createdAt,
      PaidBy paidBy) {
    return new VoiceCall(id, botId, conversationId, externalCallId, direction, outcome, startedAt,
        endedAt, durationSeconds, transcript, summary, createdAt, paidBy);
  }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }

  private static String blankToNull(String value) {
    return (value == null || value.isBlank()) ? null : value;
  }

  public VoiceCallId id() { return id; }
  public BotId botId() { return botId; }
  public ConversationId conversationId() { return conversationId; }
  public String externalCallId() { return externalCallId; }
  public String direction() { return direction; }
  public String outcome() { return outcome; }
  public Instant startedAt() { return startedAt; }
  public Optional<Instant> endedAt() { return Optional.ofNullable(endedAt); }
  public int durationSeconds() { return durationSeconds; }
  public Optional<String> transcript() { return Optional.ofNullable(transcript); }
  public Optional<String> summary() { return Optional.ofNullable(summary); }
  public Instant createdAt() { return createdAt; }
  public PaidBy paidBy() { return paidBy; }
}
