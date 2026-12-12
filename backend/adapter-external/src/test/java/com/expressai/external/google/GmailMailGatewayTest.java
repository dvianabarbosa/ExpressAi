package com.expressai.external.google;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.MailGateway;
import com.expressai.domain.valuetype.Email;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class GmailMailGatewayTest {

  private RestTemplate restTemplate;
  private MockRestServiceServer server;
  private MailGateway gateway;

  @BeforeEach
  void setUp() {
    restTemplate = new RestTemplate();
    server = MockRestServiceServer.bindTo(restTemplate).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://gmail.googleapis.test/gmail/v1")
        .requestFactory(restTemplate.getRequestFactory())
        .build();
    gateway = new GmailMailGateway(client);
  }

  @Test
  void sendEmailPostsBase64UrlRfc822MessageWithBearerToken() {
    server.expect(requestTo("https://gmail.googleapis.test/gmail/v1/users/me/messages/send"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer acc-99"))
        .andExpect(jsonPath("$.raw").exists())
        .andRespond(withSuccess(
            "{\"id\":\"msg-1\",\"threadId\":\"thr-1\"}", MediaType.APPLICATION_JSON));

    gateway.sendEmail("acc-99", Email.of("alice@example.com"), "Hello", "Body line 1");

    server.verify();
  }

  @Test
  void rfc822EncodingIsValidBase64UrlAndCarriesHeadersAndBody() {
    java.util.concurrent.atomic.AtomicReference<String> capturedRaw = new java.util.concurrent.atomic.AtomicReference<>();
    server.expect(requestTo("https://gmail.googleapis.test/gmail/v1/users/me/messages/send"))
        .andExpect(jsonPath("$.raw", new org.hamcrest.BaseMatcher<String>() {
          @Override
          public boolean matches(Object actual) {
            capturedRaw.set((String) actual);
            return actual != null;
          }

          @Override
          public void describeTo(org.hamcrest.Description description) {
            description.appendText("any non-null string");
          }
        }))
        .andRespond(withSuccess("{\"id\":\"x\"}", MediaType.APPLICATION_JSON));

    gateway.sendEmail("acc-1", Email.of("bob@example.com"), "Subj", "The Body");

    String raw = capturedRaw.get();
    String decoded = new String(Base64.getUrlDecoder().decode(raw));
    assertThat(decoded)
        .contains("To: bob@example.com")
        .contains("Subject: Subj")
        .contains("Content-Type: text/plain; charset=utf-8")
        .contains("\r\n\r\nThe Body");
  }
}
