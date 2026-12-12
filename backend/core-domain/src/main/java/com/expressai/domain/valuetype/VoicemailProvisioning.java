package com.expressai.domain.valuetype;

import com.expressai.domain.enums.VoicemailStatus;
import java.time.Instant;
import java.util.Objects;

/** The state of the bot's voice line on Meta — {@code calling.voicemail} and, since V124, the call
 *  button itself — as the platform last left it (V111). {@link #NONE} when never requested or
 *  turned off again. Immutable: every transition returns a new
 *  value. The script and the phone number id are kept on every state: together they identify
 *  the request, and {@code Bot.syncVoicemailRequest} only opens a new one when the pair changes
 *  — which is what keeps a FAILED row terminal and a READY row untouched. */
public record VoicemailProvisioning(
    VoicemailStatus status,
    String script,
    String phoneNumberId,
    String mediaId,
    Instant requestedAt,
    Instant configuredAt,
    String error) {

  /** Meta's {@code timeout_seconds}: long enough that a cold-started agent still wins the race,
   *  short enough that the caller is not left listening to a ring (runbook, 2026-08-06). */
  public static final int TIMEOUT_SECONDS = 20;
  public static final int MAX_SCRIPT_CHARS = 600;
  public static final int MAX_ERROR_CHARS = 500;
  public static final VoicemailProvisioning NONE =
      new VoicemailProvisioning(null, null, null, null, null, null, null);

  public static VoicemailProvisioning pending(String script, String phoneNumberId, Instant now) {
    Objects.requireNonNull(script, "script");
    Objects.requireNonNull(phoneNumberId, "phoneNumberId");
    return new VoicemailProvisioning(VoicemailStatus.PENDING, cap(script.strip(), MAX_SCRIPT_CHARS),
        phoneNumberId, null, now, null, null);
  }

  public VoicemailProvisioning ready(String newMediaId, Instant now) {
    Objects.requireNonNull(newMediaId, "mediaId");
    return new VoicemailProvisioning(
        VoicemailStatus.READY, script, phoneNumberId, newMediaId, requestedAt, now, null);
  }

  /** Never carries the previous media id forward: a media id next to FAILED would read as
   *  evidence that Meta plays it, which this row cannot vouch for. */
  public VoicemailProvisioning failed(String reason, Instant now) {
    String text = reason == null || reason.isBlank() ? "unknown error" : reason.strip();
    return new VoicemailProvisioning(VoicemailStatus.FAILED, script, phoneNumberId, null,
        requestedAt, null, cap(text, MAX_ERROR_CHARS));
  }

  /** A request to turn the call button off on {@code phoneNumberId}. Carries no script: nothing is
   *  synthesized, and a later enable must never mistake it for a request for any announcement. */
  public static VoicemailProvisioning disabling(String phoneNumberId, Instant now) {
    Objects.requireNonNull(phoneNumberId, "phoneNumberId");
    return new VoicemailProvisioning(
        VoicemailStatus.DISABLING, null, phoneNumberId, null, now, null, null);
  }

  public boolean isPending() {
    return status == VoicemailStatus.PENDING;
  }

  public boolean isDisabling() {
    return status == VoicemailStatus.DISABLING;
  }

  /** PENDING or DISABLING: a request a provisioning run still has to carry out. */
  public boolean isAwaitingRun() {
    return isPending() || isDisabling();
  }

  /** True when {@code other} is still exactly this request (same kind, script and number) — how
   *  a run checks, before and after each Meta call, that the owner has not moved on. */
  public boolean isSameRequestAs(VoicemailProvisioning other) {
    return other != null
        && status == other.status
        && Objects.equals(script, other.script)
        && Objects.equals(phoneNumberId, other.phoneNumberId);
  }

  /** True when this row — in any status — is the request for exactly this announcement on
   *  exactly this number. */
  public boolean isFor(String candidateScript, String candidatePhoneNumberId) {
    return status != null
        && Objects.equals(script, candidateScript)
        && Objects.equals(phoneNumberId, candidatePhoneNumberId);
  }

  private static String cap(String text, int max) {
    return text.length() > max ? text.substring(0, max) : text;
  }
}
