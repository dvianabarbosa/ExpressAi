package com.expressai.external.google;

import com.expressai.application.port.out.MailGateway;
import com.expressai.domain.valuetype.Email;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class GmailMailGateway implements MailGateway {

  private static final String SEND_PATH = "/users/me/messages/send";

  private final RestClient client;

  public GmailMailGateway(RestClient googleGmailRestClient) {
    this.client = googleGmailRestClient;
  }

  @Override
  public void sendEmail(String accessToken, Email to, String subject, String body) {
    String rfc822 = "To: " + to.value() + "\r\n"
        + "Subject: " + subject + "\r\n"
        + "Content-Type: text/plain; charset=utf-8\r\n"
        + "\r\n"
        + body;
    String raw = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(rfc822.getBytes(StandardCharsets.UTF_8));

    client.post()
        .uri(SEND_PATH)
        .header("Authorization", "Bearer " + accessToken)
        .body(Map.of("raw", raw))
        .retrieve()
        .toBodilessEntity();
  }
}
