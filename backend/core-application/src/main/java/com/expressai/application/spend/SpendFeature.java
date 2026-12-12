package com.expressai.application.spend;

/** What a paid call was for. Decided by the gateway that made the call, never by the scope that
 *  attributed it: the same bot pays for chat, owner-agent and Lab work, and the report splits
 *  them. {@link #VOICE_CALL} is report-only — calls run in the Python agent and are priced from
 *  {@code voice_calls.duration_seconds} (spec 2026-09-25-account-spend-monitor §5). */
public enum SpendFeature {
  CHAT,
  OWNER_AGENT,
  OWNER_TASK,
  OWNER_READ,
  OWNER_WAKE,
  WEBSITE_KNOWLEDGE,
  INSTAGRAM_LAB,
  IMAGE,
  TRANSCRIPTION,
  VOICEMAIL_TTS,
  CLAIM_CHECK,
  VOICE_CALL
}
