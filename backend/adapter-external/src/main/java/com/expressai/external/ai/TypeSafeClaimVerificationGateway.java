package com.expressai.external.ai;

import com.expressai.application.port.out.ClaimVerificationGateway;
import com.expressai.application.port.out.OwnerAiGateway.Citation;
import com.expressai.application.port.out.UsageMeter;
import com.expressai.application.spend.SpendFeature;
import com.expressai.application.spend.UsageRecord;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** TypeSafe's Jev (docs.typesafe.ai), one {@code Choice} judgment per citation: does the quoted
 *  source support, contradict, or say nothing about the claim it was cited for — the citation
 *  cookbook's own three-way split. Every citation in a batch is asked as an independent question
 *  over the SAME request (they share no state that would make one depend on another's answer),
 *  so one report costs one Jev call regardless of how many citations it has. */
@Component
public class TypeSafeClaimVerificationGateway implements ClaimVerificationGateway {

  private static final Logger log =
      LoggerFactory.getLogger(TypeSafeClaimVerificationGateway.class);
  private static final String SYSTEMONE_PATH = "/v1/systemone";
  /** Cost bound, same spirit as the web-search caps on the reasoning gateway: a report with more
   *  citations than this only has the first {@value} checked, and the rest are left unflagged
   *  rather than growing the request without limit. A report citing this many sources in one
   *  answer is not the case this was built for. */
  private static final int MAX_CITATIONS = 20;
  private static final Map<String, String> CRITERIA = Map.of(
      "supports", "The quoted source text supports the claim: it actually says the thing being "
          + "claimed, not just something related to it.",
      "contradicts", "The quoted source text says something that conflicts with the claim.",
      "unsupported", "The quoted source text does not address the claim either way.");

  private final RestClient client;
  private final String model;
  private UsageMeter usageMeter = UsageMeter.NOOP;

  public TypeSafeClaimVerificationGateway(
      @Qualifier("typesafeRestClient") RestClient client,
      @Value("${expressai.typesafe.model:jev-latest}") String model) {
    this.client = Objects.requireNonNull(client);
    this.model = Objects.requireNonNull(model);
  }

  /** Setter-injected so tests that build the gateway by hand keep metering off. */
  @Autowired(required = false)
  public void setUsageMeter(UsageMeter usageMeter) {
    this.usageMeter = usageMeter == null ? UsageMeter.NOOP : usageMeter;
  }

  @Override
  public List<Verdict> verify(List<Citation> citations) {
    if (citations == null || citations.isEmpty()) {
      return List.of();
    }
    List<Citation> batch = citations.size() > MAX_CITATIONS
        ? List.copyOf(citations.subList(0, MAX_CITATIONS)) : List.copyOf(citations);
    if (batch.size() < citations.size()) {
      log.warn("[claim-verification] {} citations, only checking the first {}",
          citations.size(), MAX_CITATIONS);
    }

    List<Map<String, Object>> stateCitations = new ArrayList<>();
    Map<String, Object> questions = new LinkedHashMap<>();
    for (int i = 0; i < batch.size(); i++) {
      Citation c = batch.get(i);
      stateCitations.add(Map.of("claim", safe(c.claim()), "quote", safe(c.quote())));
      questions.put("c" + i, Map.of(
          "type", "choice",
          "instructions", "How does the source text at `citations[" + i + "].quote` relate to "
              + "the claim at `citations[" + i + "].claim`?",
          "criteria", CRITERIA));
    }
    Map<String, Object> body = Map.of(
        "state", Map.of("citations", stateCitations),
        "model", model,
        "questions", questions);

    SystemOneResponse response;
    try {
      response = client.post().uri(SYSTEMONE_PATH).body(body).retrieve()
          .body(SystemOneResponse.class);
    } catch (RuntimeException ex) {
      // The caller (ClaimAnnotator) already treats a thrown verify() as "send unannotated" — no
      // per-citation fallback needed here, only a log line an operator can find.
      log.warn("[claim-verification] request failed", ex);
      throw ex;
    }
    // One unit per question asked; priced per unit in expressai.spend.prices.
    usageMeter.record(UsageRecord.units(SpendFeature.CLAIM_CHECK, "typesafe", model,
        batch.size()));

    Map<String, Answer> answers = response == null || response.answers() == null
        ? Map.of() : response.answers();
    List<Verdict> verdicts = new ArrayList<>();
    for (int i = 0; i < batch.size(); i++) {
      Answer a = answers.get("c" + i);
      verdicts.add(a == null || a.choice() == null
          // The provider dropped or never answered this one: treat it as unverified rather than
          // silently omit it — a caller zipping citations against verdicts by index must not
          // have to guess which citation an answer belongs to.
          ? new Verdict(batch.get(i), Outcome.UNSUPPORTED, 0.0)
          : new Verdict(batch.get(i), outcomeOf(a.choice()), a.confidence()));
    }
    return verdicts;
  }

  private static Outcome outcomeOf(String choice) {
    return switch (choice) {
      case "supports" -> Outcome.SUPPORTS;
      case "contradicts" -> Outcome.CONTRADICTS;
      default -> Outcome.UNSUPPORTED;
    };
  }

  private static String safe(String s) {
    return s == null ? "" : s;
  }

  record SystemOneResponse(Map<String, Answer> answers) {}

  record Answer(String choice, double confidence) {}
}
