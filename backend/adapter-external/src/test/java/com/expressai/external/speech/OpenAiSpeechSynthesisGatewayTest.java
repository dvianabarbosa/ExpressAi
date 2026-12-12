package com.expressai.external.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.SpeechSynthesisGateway;
import com.expressai.application.port.out.SpeechSynthesisGateway.SynthesizedSpeech;
import com.expressai.application.port.out.VoicemailProvisioningException;
import com.expressai.application.spend.AiKeyUnavailableException;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.PaidBy;
import com.expressai.external.ai.RecordingCredentials;
import java.util.ArrayList;
import java.util.List;
import org.springframework.test.web.client.ExpectedCount;
import java.time.Duration;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class OpenAiSpeechSynthesisGatewayTest {

  private MockRestServiceServer server;
  private OpenAiSpeechSynthesisGateway gateway;
  private final RecordingCredentials credentials = RecordingCredentials.withOwnerKey();
  private final List<PaidBy> paidBy = new ArrayList<>();

  @BeforeEach
  void setUp() {
    RestTemplate template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://api.openai.test")
        .requestFactory(template.getRequestFactory())
        .build();
    gateway = new OpenAiSpeechSynthesisGateway(client, "gpt-4o-mini-tts", "marin");
    gateway.setCredentials(credentials);
    gateway.setUsageMeter(usage -> paidBy.add(usage.paidBy()));
  }

  @Test
  void anOwnerAttributedAnnouncementUsesTheOwnersKeyAndRecordsTheOwnerAsPayer() {
    byte[] ogg = OggOpusDurationTest.oggWithLastGranule(48_000L * 5);
    server.expect(requestTo("https://api.openai.test/v1/audio/speech"))
        .andExpect(header("Authorization", "Bearer " + RecordingCredentials.OWNER_KEY))
        .andRespond(withSuccess(ogg, MediaType.parseMediaType("audio/ogg")));

    try (var scope = SpendAttribution.forBot("b1")) {
      gateway.synthesize("Hola", "es");
    }

    server.verify();
    assertThat(paidBy).containsExactly(PaidBy.OWNER);
  }

  @Test
  void aRevokedOwnerKeyIsMarkedFailingAndNeverRetriedOnThePlatformKey() {
    server.expect(ExpectedCount.once(), requestTo("https://api.openai.test/v1/audio/speech"))
        .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\":{\"message\":\"Incorrect API key provided\"}}"));

    try (var scope = SpendAttribution.forBot("b1")) {
      assertThatThrownBy(() -> gateway.synthesize("Hola", "es"))
          .isInstanceOf(AiKeyUnavailableException.class);
    }

    server.verify();
    assertThat(credentials.failures).containsExactly(AiKeyFailureReason.INVALID_KEY);
  }

  @Test
  void synthesizePostsTheScriptAsOpusAndReturnsBytesWithDuration() {
    byte[] ogg = OggOpusDurationTest.oggWithLastGranule(48_000L * 15); // 15 s
    server.expect(requestTo("https://api.openai.test/v1/audio/speech"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer " + RecordingCredentials.PLATFORM_KEY))
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.model").value("gpt-4o-mini-tts"))
        .andExpect(jsonPath("$.voice").value("marin"))
        .andExpect(jsonPath("$.input").value("Hola, has llamado a Ana."))
        .andExpect(jsonPath("$.response_format").value("opus"))
        .andExpect(jsonPath("$.instructions").value(Matchers.containsString("español")))
        .andRespond(withSuccess(ogg, MediaType.parseMediaType("audio/ogg")));

    SynthesizedSpeech speech = gateway.synthesize("Hola, has llamado a Ana.", "es");

    assertThat(speech.oggOpus()).isEqualTo(ogg);
    assertThat(speech.duration()).isEqualTo(Duration.ofSeconds(15));
  }

  @Test
  void englishScriptsGetEnglishDeliveryInstructions() {
    byte[] ogg = OggOpusDurationTest.oggWithLastGranule(48_000L * 10);
    server.expect(requestTo("https://api.openai.test/v1/audio/speech"))
        .andExpect(jsonPath("$.instructions").value(Matchers.containsString("English")))
        .andRespond(withSuccess(ogg, MediaType.parseMediaType("audio/ogg")));

    gateway.synthesize("Hi, you've reached Bay Physio.", "en");

    server.verify();
  }

  @Test
  void aProviderErrorBecomesAProvisioningException() {
    server.expect(requestTo("https://api.openai.test/v1/audio/speech"))
        .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\":{\"message\":\"Incorrect API key provided\"}}"));

    assertThatThrownBy(() -> gateway.synthesize("Hola", "es"))
        .isInstanceOf(VoicemailProvisioningException.class)
        .hasMessage("Speech synthesis failed (HTTP 401)");
  }

  @Test
  void aTransportFailureBecomesAnOwnerReadableProvisioningError() {
    server.expect(requestTo("https://api.openai.test/v1/audio/speech"))
        .andRespond(request -> { throw new java.net.SocketTimeoutException("Read timed out"); });

    assertThatThrownBy(() -> gateway.synthesize("Hola", "es"))
        .isInstanceOf(VoicemailProvisioningException.class)
        .hasMessage("OpenAI did not respond in time");
  }

  @Test
  void anEmptyBodyIsAFailureNotAnEmptyAnnouncement() {
    server.expect(requestTo("https://api.openai.test/v1/audio/speech"))
        .andRespond(withSuccess(new byte[0], MediaType.parseMediaType("audio/ogg")));

    assertThatThrownBy(() -> gateway.synthesize("Hola", "es"))
        .isInstanceOf(VoicemailProvisioningException.class)
        .hasMessageContaining("no audio");
  }
}
