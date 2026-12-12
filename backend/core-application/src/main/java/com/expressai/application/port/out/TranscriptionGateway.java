package com.expressai.application.port.out;

/** Speech-to-text adapter (Whisper in the MVP). */
public interface TranscriptionGateway {

  String transcribe(String base64Audio, String mimetype);
}
