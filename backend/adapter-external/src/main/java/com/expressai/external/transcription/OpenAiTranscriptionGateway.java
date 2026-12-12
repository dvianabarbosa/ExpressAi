package com.expressai.external.transcription;

import com.expressai.application.port.out.TranscriptionGateway;
import com.expressai.application.port.out.UsageMeter;
import com.expressai.application.spend.AiCredential;
import com.expressai.application.spend.AiCredentials;
import com.expressai.application.spend.SpendFeature;
import com.expressai.application.spend.UsageRecord;
import com.expressai.domain.enums.AiProvider;
import com.expressai.external.ai.ProviderKeyErrors;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

@Component
public class OpenAiTranscriptionGateway implements TranscriptionGateway {

  private static final String PATH = "/v1/audio/transcriptions";
  private static final String MODEL = "whisper-1";

  private final RestClient client;
  private UsageMeter usageMeter = UsageMeter.NOOP;
  private AiCredentials credentials = AiCredentials.platformOnly("");

  public OpenAiTranscriptionGateway(RestClient openAiRestClient) {
    this.client = openAiRestClient;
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
  public String transcribe(String base64Audio, String mimetype) {
    byte[] audio = Base64.getDecoder().decode(base64Audio);
    String filename = "audio." + extensionFor(mimetype);

    ByteArrayResource resource = new ByteArrayResource(audio) {
      @Override
      public String getFilename() {
        return filename;
      }
    };

    MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
    form.add("file", resource);
    form.add("model", MODEL);
    // verbose_json adds the audio duration Whisper bills by; the text field is unchanged.
    form.add("response_format", "verbose_json");

    AiCredential credential = credentials.resolve(AiProvider.OPENAI);
    TranscriptionResponse response = ProviderKeyErrors.call(AiProvider.OPENAI, credentials,
        credential, () -> client.post()
            .uri(PATH)
            .header("Authorization", "Bearer " + credential.apiKey())
            .contentType(MediaType.MULTIPART_FORM_DATA)
            .body(form)
            .retrieve()
            .body(TranscriptionResponse.class));

    if (response != null && response.duration != null) {
      usageMeter.record(UsageRecord.units(SpendFeature.TRANSCRIPTION, "openai", MODEL,
          (long) Math.ceil(response.duration)).paidBy(credential.paidBy()));
    }
    if (response == null || response.text == null) return "";
    return response.text.trim();
  }

  private static String extensionFor(String mimetype) {
    String base = mimetype.split(";")[0].trim().toLowerCase();
    return switch (base) {
      case "audio/ogg", "audio/opus" -> "ogg";
      case "audio/mpeg" -> "mp3";
      case "audio/mp4", "audio/m4a", "audio/x-m4a" -> "m4a";
      case "audio/wav", "audio/x-wav" -> "wav";
      case "audio/webm" -> "webm";
      default -> "ogg";
    };
  }

  record TranscriptionResponse(String text, Double duration) {}
}
