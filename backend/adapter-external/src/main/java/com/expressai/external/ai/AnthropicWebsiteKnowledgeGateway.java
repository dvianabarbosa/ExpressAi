package com.expressai.external.ai;

import com.expressai.application.port.out.UsageMeter;
import com.expressai.application.port.out.WebsiteKnowledgeException;
import com.expressai.application.port.out.WebsiteKnowledgeGateway;
import com.expressai.application.spend.AiCredential;
import com.expressai.application.spend.AiCredentials;
import com.expressai.application.spend.SpendFeature;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.valuetype.WebsiteKnowledge;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** One non-streaming call with Anthropic's server-side {@code web_fetch}: the model reads the
 *  homepage plus up to three internal pages and writes the brief itself. The page contents
 *  never leave the provider — only the brief comes back — which is what keeps this a single
 *  request rather than a crawler. Same tool family the owner admin gateway already runs. */
@Component
public class AnthropicWebsiteKnowledgeGateway implements WebsiteKnowledgeGateway {

  private static final Logger log = LoggerFactory.getLogger(AnthropicWebsiteKnowledgeGateway.class);
  private static final String MESSAGES_PATH = "/v1/messages";
  static final int MAX_WEB_FETCHES = 4;
  static final int MAX_TOKENS = 4000;
  static final String NO_CONTENT = "NO_CONTENT";

  static final String SYSTEM_PROMPT = """
      You write the knowledge brief a customer-service assistant will rely on to answer \
      questions about one business. Fetch the homepage you are given; then fetch at most three \
      more pages from the same site that carry facts (services or menu, prices, hours, location, \
      contact, booking, policies, FAQ). Write the brief in the language you are told, under \
      6000 characters, as plain sections with short lines. Only facts that appear on the pages \
      you read: never infer prices, hours, or contact details. When a fact is a price, hours, or \
      an address, add the URL of the page it came from. If the site is unreachable or has no \
      usable content, answer with exactly NO_CONTENT on the first line and one line saying why.""";

  record Response(List<Map<String, Object>> content, String stop_reason,
      Map<String, Object> container, Map<String, Object> usage) {}

  private final RestClient client;
  private final String model;
  private UsageMeter usageMeter = UsageMeter.NOOP;
  private AiCredentials credentials = AiCredentials.platformOnly("");

  /** Setter-injected so tests that build the gateway by hand keep metering off. */
  @Autowired(required = false)
  public void setUsageMeter(UsageMeter usageMeter) {
    this.usageMeter = usageMeter == null ? UsageMeter.NOOP : usageMeter;
  }

  @Autowired(required = false)
  public void setCredentials(AiCredentials credentials) {
    this.credentials = credentials == null ? AiCredentials.platformOnly("") : credentials;
  }

  public AnthropicWebsiteKnowledgeGateway(
      @Qualifier("websiteKnowledgeAnthropicRestClient") RestClient client,
      @Value("${expressai.ai.anthropic.admin-model:claude-sonnet-5}") String model) {
    this.client = client;
    this.model = model;
  }

  @Override
  public String fetchBrief(String websiteUrl, String language, String businessName) {
    String userMessage = "Business: " + businessName + "\nWebsite: " + websiteUrl
        + "\nWrite the brief in this language: " + language;
    List<Map<String, Object>> messages = new ArrayList<>();
    messages.add(Map.of("role", "user", "content", userMessage));

    Response response = call(messages, null);
    if ("pause_turn".equals(response.stop_reason())) {
      // The provider paused mid-fetch; resume ONCE with the turn replayed verbatim (the owner
      // gateway's continuation rule), then give up rather than loop.
      messages.add(Map.of("role", "assistant", "content", response.content()));
      response = call(messages, containerId(response));
    }
    if ("max_tokens".equals(response.stop_reason())) {
      log.warn("[website-knowledge] brief truncated at the output ceiling for {}", websiteUrl);
    }
    String text = textOf(response).strip();
    if (text.isEmpty()) {
      throw new WebsiteKnowledgeException("empty answer from the model");
    }
    if (text.startsWith(NO_CONTENT)) {
      String why = text.substring(NO_CONTENT.length()).strip();
      throw new WebsiteKnowledgeException(why.isEmpty() ? "no usable content" : why);
    }
    return text.length() > WebsiteKnowledge.MAX_BRIEF_CHARS
        ? text.substring(0, WebsiteKnowledge.MAX_BRIEF_CHARS)
        : text;
  }

  private Response call(List<Map<String, Object>> messages, String containerId) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("model", model);
    body.put("max_tokens", MAX_TOKENS);
    body.put("system", SYSTEM_PROMPT);
    body.put("messages", messages);
    body.put("tools", List.of(Map.of(
        "type", "web_fetch_20260209", "name", "web_fetch", "max_uses", MAX_WEB_FETCHES)));
    if (containerId != null) {
      body.put("container", containerId);
    }
    AiCredential credential = credentials.resolve(AiProvider.ANTHROPIC);
    try {
      Response response = ProviderKeyErrors.call(AiProvider.ANTHROPIC, credentials, credential,
          () -> client.post().uri(MESSAGES_PATH).header("x-api-key", credential.apiKey())
              .body(body).retrieve().body(Response.class));
      if (response == null) {
        throw new WebsiteKnowledgeException("empty answer from the provider");
      }
      var usage = AnthropicUsage.of(response.usage(), SpendFeature.WEBSITE_KNOWLEDGE, model);
      if (usage != null) {
        usageMeter.record(usage.paidBy(credential.paidBy()));
      }
      return response;
    } catch (RestClientException ex) {
      log.warn("[website-knowledge] provider call failed: {}", ex.getMessage());
      throw new WebsiteKnowledgeException("provider error: " + ex.getMessage(), ex);
    }
  }

  private static String containerId(Response response) {
    return response.container() != null && response.container().get("id") != null
        ? String.valueOf(response.container().get("id"))
        : null;
  }

  private static String textOf(Response response) {
    StringBuilder sb = new StringBuilder();
    if (response.content() == null) {
      return "";
    }
    for (Map<String, Object> block : response.content()) {
      if ("text".equals(block.get("type")) && block.get("text") != null) {
        sb.append(block.get("text"));
      }
    }
    return sb.toString();
  }
}
