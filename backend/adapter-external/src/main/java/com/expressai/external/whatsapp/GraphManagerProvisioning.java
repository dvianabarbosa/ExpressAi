package com.expressai.external.whatsapp;

import com.expressai.application.port.out.ManagerProvisioning;
import com.expressai.application.service.support.PhoneNumbers;
import com.expressai.domain.exception.AssistantConflictException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.Map;
import java.util.logging.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Never log Graph bodies or propagate transport errors that can contain credentials. */
@Component
public class GraphManagerProvisioning implements ManagerProvisioning {
  private static final Logger log = Logger.getLogger(GraphManagerProvisioning.class.getName());
  private final RestClient client;
  private final String version;
  private final ObjectMapper json;
  private final String override;
  private final String verify;

  public GraphManagerProvisioning(RestClient wabaGraphRestClient,
      @Value("${expressai.whatsapp.waba.api-version:v23.0}") String version, ObjectMapper json,
      @Value("${expressai.whatsapp.waba.webhook-override-url:}") String override,
      @Value("${expressai.whatsapp.waba.verify-token:}") String verify) {
    this.client = wabaGraphRestClient;
    this.version = version;
    this.json = json;
    this.override = override.strip();
    this.verify = verify;
  }

  /** Meta's constants only: anything else could be content. */
  private static String word(String value) {
    return value.matches("[A-Z_]{1,40}") ? value : "other";
  }

  private static AssistantConflictException refused() {
    return new AssistantConflictException("manager_unconfirmed", "Meta did not confirm the number.");
  }

  @Override public Phone inspect(String wabaId, String phoneId) {
    try {
      String cursor = null;
      do {
        String path = "/{v}/{id}/phone_numbers?fields=id,display_phone_number,is_on_biz_app,"
            + "platform_type,status&limit=100";
        var request = cursor == null ? client.get().uri(path, version, wabaId)
            : client.get().uri(path + "&after={cursor}", version, wabaId, cursor);
        JsonNode page = json.readTree(request.retrieve().body(String.class));
        if (!page.path("data").isArray()) throw refused();
        for (var item : page.path("data")) {
          if (!phoneId.equals(item.path("id").asText())) continue;
          var app = item.path("is_on_biz_app");
          if (!app.isBoolean()) {
            log.warning("[manager-pool] refused: Meta did not say whether the number is on the app");
            throw refused();
          }
          if (app.booleanValue()) return new Phone(null, true, false);
          String digits = PhoneNumbers.digitsOnly(item.path("display_phone_number").textValue());
          if (digits == null || !digits.matches("[1-9][0-9]{1,14}")) throw refused();
          String platform = item.path("platform_type").asText();
          String status = item.path("status").asText();
          if ("CLOUD_API".equals(platform) && "CONNECTED".equals(status)) {
            return new Phone(digits, false, true);
          }
          if (("NOT_APPLICABLE".equals(platform) || "CLOUD_API".equals(platform))
              && ("PENDING".equals(status) || "UNREGISTERED".equals(status))) {
            return new Phone(digits, false, false);
          }
          log.warning("[manager-pool] refused: platform=" + word(platform) + " status=" + word(status));
          throw refused();
        }
        var paging = page.path("paging");
        String next = paging.path("cursors").path("after").textValue();
        if (!paging.hasNonNull("next") || next == null || next.equals(cursor)) break;
        cursor = next;
      } while (true);
    } catch (IOException | RuntimeException ignored) {
      throw refused();
    }
    throw refused();
  }

  @Override public void register(String phoneId, String pin) {
    post(phoneId, "register", Map.of("messaging_product", "whatsapp", "pin", pin));
  }

  @Override public void subscribe(String wabaId) {
    post(wabaId, "subscribed_apps", override.isEmpty() ? Map.of()
        : Map.of("override_callback_uri", override, "verify_token", verify));
  }

  private void post(String id, String edge, Map<String, String> body) {
    try {
      String result = client.post().uri("/{v}/{id}/{edge}", version, id, edge)
          .body(body).retrieve().body(String.class);
      if (!json.readTree(result).path("success").booleanValue()) throw refused();
    } catch (IOException | RuntimeException ignored) {
      throw refused();
    }
  }
}
