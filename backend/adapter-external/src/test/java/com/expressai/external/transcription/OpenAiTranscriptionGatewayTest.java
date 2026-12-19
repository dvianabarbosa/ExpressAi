package com.expressai.external.transcription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.TranscriptionGateway;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.application.spend.SpendCapReachedException;
import com.expressai.domain.enums.PaidBy;
import com.expressai.external.ai.RecordingCredentials;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.ExpectedCount;
import java.util.Base64;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class OpenAiTranscriptionGatewayTest {

  private RestTemplate restTemplate;
  private MockRestServiceServer server;
  private OpenAiTranscriptionGateway gateway;
  private final RecordingCredentials credentials = RecordingCredentials.platformOnly();
  private final List<PaidBy> paidBy = new ArrayList<>();

  @BeforeEach
  void setUp() {
    restTemplate = new RestTemplate();
    server = MockRestServiceServer.bindTo(restTemplate).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://api.openai.test")
        .requestFactory(restTemplate.getRequestFactory())
        .build();
    gateway = new OpenAiTranscriptionGateway(client);
    gateway.setCredentials(credentials);
    gateway.setUsageMeter(usage -> paidBy.add(usage.paidBy()));
  }

  private static final String AUDIO = Base64.getEncoder().encodeToString("RIFF....".getBytes());

  @Test
  void aVoiceNoteUsesThePlatformKeyAndRecordsThePlatformAsPayer() {
    server.expect(requestTo("https://api.openai.test/v1/audio/transcriptions"))
        .andExpect(header("Authorization", "Bearer " + RecordingCredentials.PLATFORM_KEY))
        .andRespond(withSuccess("{\"text\":\"hi\",\"duration\":4.2}", MediaType.APPLICATION_JSON));

    try (var scope = SpendAttribution.forBot("b1")) {
      assertThat(gateway.transcribe(AUDIO, "audio/ogg")).isEqualTo("hi");
    }

    server.verify();
    assertThat(paidBy).containsExactly(PaidBy.PLATFORM);
  }

  @Test
  void aVoiceNoteIsRefusedOnceTheAllowanceIsUsed() {
    RecordingCredentials platform = RecordingCredentials.platformOnly();
    gateway.setCredentials(platform);
    server.expect(requestTo("https://api.openai.test/v1/audio/transcriptions"))
        .andExpect(header("Authorization", "Bearer " + RecordingCredentials.PLATFORM_KEY))
        .andRespond(withSuccess("{\"text\":\"hi\"}", MediaType.APPLICATION_JSON));
    gateway.transcribe(AUDIO, "audio/ogg");
    server.verify();

    platform.refuse = true;
    assertThatThrownBy(() -> gateway.transcribe(AUDIO, "audio/ogg"))
        .isInstanceOf(SpendCapReachedException.class);
  }

  @Test
  void transcribePostsMultipartWithAudioAndReturnsText() {
    String audio = Base64.getEncoder().encodeToString("RIFF....".getBytes());
    server.expect(requestTo("https://api.openai.test/v1/audio/transcriptions"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer " + RecordingCredentials.PLATFORM_KEY))
        .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
        .andExpect(content().string(Matchers.allOf(
            Matchers.containsString("name=\"file\""),
            Matchers.containsString("name=\"model\""),
            Matchers.containsString("whisper-1"),
            Matchers.containsString("filename=\"audio.ogg\""))))
        .andRespond(withSuccess(
            "{\"text\":\"  hello world  \"}", MediaType.APPLICATION_JSON));

    String text = gateway.transcribe(audio, "audio/ogg; codecs=opus");

    assertThat(text).isEqualTo("hello world");
  }

  @Test
  void mp3MimetypeYieldsMp3FilenameExtension() {
    String audio = Base64.getEncoder().encodeToString("ID3....".getBytes());
    server.expect(requestTo("https://api.openai.test/v1/audio/transcriptions"))
        .andExpect(content().string(Matchers.containsString("filename=\"audio.mp3\"")))
        .andRespond(withSuccess("{\"text\":\"a\"}", MediaType.APPLICATION_JSON));

    gateway.transcribe(audio, "audio/mpeg");
  }

  @Test
  void unknownMimetypeFallsBackToOgg() {
    String audio = Base64.getEncoder().encodeToString("?".getBytes());
    server.expect(requestTo("https://api.openai.test/v1/audio/transcriptions"))
        .andExpect(content().string(Matchers.containsString("filename=\"audio.ogg\"")))
        .andRespond(withSuccess("{\"text\":\"a\"}", MediaType.APPLICATION_JSON));

    gateway.transcribe(audio, "audio/exotic");
  }
}
