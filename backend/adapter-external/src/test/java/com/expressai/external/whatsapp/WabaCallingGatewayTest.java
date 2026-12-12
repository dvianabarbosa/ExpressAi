package com.expressai.external.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.VoicemailProvisioningException;
import com.expressai.application.port.out.WhatsappCallingGateway;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class WabaCallingGatewayTest {

  private static final byte[] OGG = {'O', 'g', 'g', 'S', 0, 2};

  private MockRestServiceServer server;
  private WhatsappCallingGateway gateway;

  @BeforeEach
  void setUp() {
    RestTemplate template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://graph.facebook.test")
        .defaultHeader("Authorization", "Bearer waba-test-token")
        .requestFactory(template.getRequestFactory())
        .build();
    gateway = new WabaCallingGateway(
        client, "v23.0", new ObjectMapper(), "sip.example.org", 5061);
  }

  @Test
  void uploadPostsMultipartWithTheVoicemailUseCaseAndReturnsTheMediaId() {
    server.expect(requestTo("https://graph.facebook.test/v23.0/PNID_1/media"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer waba-test-token"))
        .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
        .andExpect(content().string(Matchers.allOf(
            Matchers.containsString("name=\"messaging_product\""),
            Matchers.containsString("whatsapp"),
            Matchers.containsString("name=\"use_case\""),
            Matchers.containsString("CALL_VOICEMAIL_ANNOUNCEMENT"),
            Matchers.containsString("name=\"file\""),
            Matchers.containsString("filename=\"voicemail.ogg\""),
            Matchers.containsString("Content-Type: audio/ogg"),
            // A `type` field alongside `use_case` reproduces Meta's "Failed to parse the request
            // body parameters" (runbook, probed 2026-08-06) — it must never be sent.
            Matchers.not(Matchers.containsString("name=\"type\"")))))
        .andRespond(withSuccess("{\"id\":\"2099661450928225\"}", MediaType.APPLICATION_JSON));

    String mediaId = gateway.uploadVoicemailAnnouncement("PNID_1", OGG);

    assertThat(mediaId).isEqualTo("2099661450928225");
    server.verify();
  }

  @Test
  void uploadSurfacesMetasMessageOnFailure() {
    server.expect(requestTo("https://graph.facebook.test/v23.0/PNID_1/media"))
        .andRespond(withStatus(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\":{\"message\":\"(#100) Failed to parse the request body parameters\","
                + "\"code\":100}}"));

    assertThatThrownBy(() -> gateway.uploadVoicemailAnnouncement("PNID_1", OGG))
        .isInstanceOf(VoicemailProvisioningException.class)
        .hasMessage("(#100) Failed to parse the request body parameters");
  }

  @Test
  void uploadWithoutAnIdInTheResponseFails() {
    server.expect(requestTo("https://graph.facebook.test/v23.0/PNID_1/media"))
        .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> gateway.uploadVoicemailAnnouncement("PNID_1", OGG))
        .isInstanceOf(VoicemailProvisioningException.class)
        .hasMessageContaining("no media id");
  }

  @Test
  void enableVoicemailPostsOnlyTheVoicemailField() {
    server.expect(requestTo("https://graph.facebook.test/v23.0/PNID_1/settings"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(content().json("{"
            + "\"calling\":{"
            + "\"voicemail\":{"
            + "\"status\":\"ENABLED\","
            + "\"triggers\":[\"REJECT\",\"TIMEOUT\"],"
            + "\"audio\":{\"default\":{"
            + "\"announcement_media_id\":\"2099661450928225\","
            + "\"timeout_seconds\":20}}}}}", true))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

    gateway.enableVoicemail("PNID_1", "2099661450928225", 20);

    server.verify();
  }

  // Timeouts, DNS failures and connection resets surface from RestClient as
  // ResourceAccessException, not RestClientResponseException; its Spring message must not land
  // on the owner's status pill.

  @Test
  void anUploadTransportFailureBecomesAnOwnerReadableProvisioningError() {
    server.expect(requestTo("https://graph.facebook.test/v23.0/PNID_1/media"))
        .andRespond(request -> { throw new java.net.SocketTimeoutException("Read timed out"); });

    assertThatThrownBy(() -> gateway.uploadVoicemailAnnouncement("PNID_1", OGG))
        .isInstanceOf(VoicemailProvisioningException.class)
        .hasMessage("Meta did not respond in time");
  }

  @Test
  void aSettingsTransportFailureBecomesAnOwnerReadableProvisioningError() {
    server.expect(requestTo("https://graph.facebook.test/v23.0/PNID_1/settings"))
        .andRespond(request -> { throw new java.net.ConnectException("Connection refused"); });

    assertThatThrownBy(() -> gateway.enableVoicemail("PNID_1", "m", 20))
        .isInstanceOf(VoicemailProvisioningException.class)
        .hasMessage("Meta did not respond in time");
  }

  @Test
  void enableVoicemailPrefersMetasUserFacingMessage() {
    server.expect(requestTo("https://graph.facebook.test/v23.0/PNID_1/settings"))
        .andRespond(withStatus(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\":{\"message\":\"Invalid parameter\","
                + "\"error_user_msg\":\"Calling is not enabled on this number\"}}"));

    assertThatThrownBy(() -> gateway.enableVoicemail("PNID_1", "m", 20))
        .isInstanceOf(VoicemailProvisioningException.class)
        .hasMessage("Calling is not enabled on this number");
  }

  @Test
  void enableCallingPostsTheProvenLinePayloadWithHoursOpenAllWeek() {
    // The exact payload verified 2026-08-05 (runbook): SDES, G.711, the LiveKit SIP ingress, and
    // call hours ENABLED 0001-2359 every day (DISABLED means no calls; 0000 is rejected). No
    // voicemail field: Meta merges per top-level calling field, so voicemail stays as provisioned.
    StringBuilder days = new StringBuilder();
    for (String day : new String[] {
        "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY"}) {
      if (days.length() > 0) days.append(',');
      days.append("{\"day_of_week\":\"").append(day)
          .append("\",\"open_time\":\"0001\",\"close_time\":\"2359\"}");
    }
    server.expect(requestTo("https://graph.facebook.test/v23.0/PNID_1/settings"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(content().json("{\"calling\":{"
            + "\"status\":\"ENABLED\","
            + "\"call_icon_visibility\":\"DEFAULT\","
            + "\"srtp_key_exchange_protocol\":\"SDES\","
            + "\"audio\":{\"additional_codecs\":[\"PCMA\",\"PCMU\"]},"
            + "\"sip\":{\"status\":\"ENABLED\",\"servers\":["
            + "{\"hostname\":\"sip.example.org\",\"port\":\"5061\"}]},"
            + "\"call_hours\":{\"status\":\"ENABLED\",\"timezone_id\":\"Europe/Madrid\","
            + "\"weekly_operating_hours\":[" + days + "]}}}", true))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

    gateway.enableCalling("PNID_1", "Europe/Madrid");

    server.verify();
  }

  @Test
  void disableCallingPostsOnlyTheStatus() {
    server.expect(requestTo("https://graph.facebook.test/v23.0/PNID_1/settings"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("{\"calling\":{\"status\":\"DISABLED\"}}", true))
        .andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));

    gateway.disableCalling("PNID_1");

    server.verify();
  }

  @Test
  void enableCallingSurfacesMetasMessageOnFailure() {
    server.expect(requestTo("https://graph.facebook.test/v23.0/PNID_1/settings"))
        .andRespond(withStatus(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\":{\"message\":\"Calling API is not available for this number\"}}"));

    assertThatThrownBy(() -> gateway.enableCalling("PNID_1", "Europe/Madrid"))
        .isInstanceOf(VoicemailProvisioningException.class)
        .hasMessage("Calling API is not available for this number");
  }

  @Test
  void enableCallingWithoutASipEndpointChangesNothingAtMeta() {
    RestClient client = RestClient.builder()
        .baseUrl("https://graph.facebook.test")
        .requestFactory(new RestTemplate().getRequestFactory())
        .build();
    // The mock server stays unbound to this client: any request it made would fail on connect, and
    // the guard must throw before building one.
    WhatsappCallingGateway unconfigured =
        new WabaCallingGateway(client, "v23.0", new ObjectMapper(), "", 5061);

    assertThatThrownBy(() -> unconfigured.enableCalling("PNID_1", "Europe/Madrid"))
        .isInstanceOf(VoicemailProvisioningException.class)
        .hasMessageContaining("no SIP endpoint configured");
    server.verify();
  }
}
