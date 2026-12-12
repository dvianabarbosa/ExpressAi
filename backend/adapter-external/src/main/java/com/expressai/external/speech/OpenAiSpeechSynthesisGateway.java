package com.expressai.external.speech;

import com.expressai.application.port.out.SpeechSynthesisGateway;
import com.expressai.application.port.out.UsageMeter;
import com.expressai.application.port.out.VoicemailProvisioningException;
import com.expressai.application.spend.AiCredential;
import com.expressai.application.spend.AiCredentials;
import com.expressai.application.spend.SpendFeature;
import com.expressai.application.spend.UsageRecord;
import com.expressai.domain.enums.AiProvider;
import com.expressai.external.ai.ProviderKeyErrors;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** OpenAI speech for the voicemail announcement. {@code response_format: opus} yields the
 *  Ogg/OPUS container Meta requires, so no ffmpeg lives in the app image. The voice defaults to
 *  the live agent's realtime voice ({@code marin}) so the recording and the agent that answers a
 *  connected call sound like the same person. Reuses {@code openAiRestClient} (same key and
 *  timeouts as transcription). */
@Component
public class OpenAiSpeechSynthesisGateway implements SpeechSynthesisGateway {

  private static final String PATH = "/v1/audio/speech";
  private static final String INSTRUCTIONS_ES =
      "Habla en español de España, con acento peninsular neutro. Tono cálido, cercano y "
          + "profesional. Ritmo tranquilo y claro, sin prisa y sin sonar a locución comercial.";
  private static final String INSTRUCTIONS_EN =
      "Speak clear, natural English. Warm, friendly and professional. Calm, unhurried pace, "
          + "never like a commercial voice-over.";

  private final RestClient client;
  private final String model;
  private final String voice;
  private UsageMeter usageMeter = UsageMeter.NOOP;
  private AiCredentials credentials = AiCredentials.platformOnly("");

  public OpenAiSpeechSynthesisGateway(
      RestClient openAiRestClient,
      @Value("${expressai.voice.voicemail.tts-model:gpt-4o-mini-tts}") String model,
      @Value("${expressai.voice.voicemail.tts-voice:marin}") String voice) {
    this.client = Objects.requireNonNull(openAiRestClient, "openAiRestClient");
    this.model = Objects.requireNonNull(model, "model");
    this.voice = Objects.requireNonNull(voice, "voice");
  }

  /** Setter-injected so tests that build the gateway by hand keep metering off. */
  @Autowired(required = false)
  public void setUsageMeter(UsageMeter usageMeter) {
    this.usageMeter = usageMeter == null ? UsageMeter.NOOP : usageMeter;
  }

  @Autowired(required = false)
  public void setCredentials(AiCredentials credentials) {
    this.credentials = credentials == null ? AiCredentials.platformOnly("") : credentials;
  }

  @Override
  public SynthesizedSpeech synthesize(String text, String language) {
    AiCredential credential = credentials.resolve(AiProvider.OPENAI);
    byte[] audio;
    try {
      audio = ProviderKeyErrors.call(AiProvider.OPENAI, credentials, credential,
          () -> client.post()
              .uri(PATH)
              .header("Authorization", "Bearer " + credential.apiKey())
              .contentType(MediaType.APPLICATION_JSON)
              .body(Map.of(
                  "model", model,
                  "voice", voice,
                  "input", text,
                  "instructions", instructionsFor(language),
                  "response_format", "opus"))
              .retrieve()
              .body(byte[].class));
    } catch (RestClientResponseException ex) {
      throw new VoicemailProvisioningException(
          "Speech synthesis failed (HTTP " + ex.getStatusCode().value() + ")", ex);
    } catch (ResourceAccessException ex) {
      // Timeouts, DNS failures and resets: a short sentence for the owner's pill, not Spring's.
      throw new VoicemailProvisioningException("OpenAI did not respond in time", ex);
    }
    if (audio == null || audio.length == 0) {
      throw new VoicemailProvisioningException("Speech synthesis returned no audio");
    }
    try {
      SynthesizedSpeech speech = new SynthesizedSpeech(audio, OggOpusDuration.of(audio));
      usageMeter.record(UsageRecord.units(SpendFeature.VOICEMAIL_TTS, "openai", model,
          Math.max(1, speech.duration().toSeconds())).paidBy(credential.paidBy()));
      return speech;
    } catch (IllegalArgumentException ex) {
      throw new VoicemailProvisioningException(
          "Speech synthesis did not return Ogg/OPUS: " + ex.getMessage(), ex);
    }
  }

  private static String instructionsFor(String language) {
    return "en".equalsIgnoreCase(language == null ? "" : language.strip())
        ? INSTRUCTIONS_EN : INSTRUCTIONS_ES;
  }
}
