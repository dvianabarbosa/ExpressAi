package com.expressai.application.port.out;

import java.time.Duration;

/** Text-to-speech for the voicemail announcement (OpenAI speech in the MVP). Returns Ogg/OPUS —
 *  the only container/codec Meta accepts for {@code calling.voicemail} — with its measured
 *  length, so the caller can refuse anything at or over Meta's 60-second limit before uploading
 *  it and reading an opaque error back. */
public interface SpeechSynthesisGateway {

  /** @throws VoicemailProvisioningException when the provider fails; the message is what the
   *      owner sees on the status pill. */
  SynthesizedSpeech synthesize(String text, String language);

  record SynthesizedSpeech(byte[] oggOpus, Duration duration) {}
}
