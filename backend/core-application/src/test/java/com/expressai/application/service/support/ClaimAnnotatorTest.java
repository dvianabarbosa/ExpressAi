package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.ClaimVerificationGateway.Outcome;
import com.expressai.application.port.out.ClaimVerificationGateway.Verdict;
import com.expressai.application.port.out.OwnerAiGateway.Citation;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClaimAnnotatorTest {

  private static final Instant NOW = Instant.parse("2026-09-22T10:00:00Z");

  private static Bot bot() {
    return Bot.create(BotId.of("b-1"), UserId.of("u-1"), "Ana", "p", NOW.minusSeconds(86400));
  }

  private static ClaimAnnotator annotatorReturning(List<Verdict> verdicts) {
    return new ClaimAnnotator(citations -> verdicts);
  }

  @Test
  void skipsVerificationAndReturnsReplyUnchangedWhenThereAreNoCitations() {
    ClaimAnnotator annotator = new ClaimAnnotator(citations -> {
      throw new AssertionError("verify() must not be called with no citations");
    });

    String out = annotator.annotate(bot(), "All good.", List.of());

    assertThat(out).isEqualTo("All good.");
  }

  @Test
  void leavesAConfirmedClaimAlone() {
    Citation c = new Citation("Casa Pepe is open Sundays.", "Open every Sunday.", "https://x");
    ClaimAnnotator annotator = annotatorReturning(
        List.of(new Verdict(c, Outcome.SUPPORTS, 0.95)));

    String out = annotator.annotate(bot(), "Casa Pepe is open Sundays.", List.of(c));

    assertThat(out).isEqualTo("Casa Pepe is open Sundays.");
  }

  @Test
  void appendsAFooterForAContradictedClaim() {
    Citation c = new Citation("Casa Pepe is open Sundays.", "Closed Sundays.", "https://x");
    ClaimAnnotator annotator = annotatorReturning(
        List.of(new Verdict(c, Outcome.CONTRADICTS, 0.9)));

    String out = annotator.annotate(bot(), "Casa Pepe is open Sundays.", List.of(c));

    assertThat(out)
        .startsWith("Casa Pepe is open Sundays.")
        .contains("No he podido confirmar en la fuente")
        .contains("Casa Pepe is open Sundays.");
  }

  @Test
  void appendsAFooterForAnUnsupportedClaim() {
    Citation c = new Citation("They deliver nationwide.", "We ship locally.", "https://x");
    ClaimAnnotator annotator = annotatorReturning(
        List.of(new Verdict(c, Outcome.UNSUPPORTED, 0.7)));

    String out = annotator.annotate(bot(), "They deliver nationwide.", List.of(c));

    assertThat(out).contains("⚠️");
  }

  @Test
  void aSupportedClaimBelowTheConfidenceFloorIsStillFlagged() {
    Citation c = new Citation("Prices went up in June.", "Prices changed in June.", "https://x");
    ClaimAnnotator annotator = annotatorReturning(
        List.of(new Verdict(c, Outcome.SUPPORTS, 0.5)));

    String out = annotator.annotate(bot(), "Prices went up in June.", List.of(c));

    assertThat(out).contains("⚠️");
  }

  @Test
  void onlyFlaggedCitationsAppearInTheFooterAmongSeveral() {
    Citation good = new Citation("Open Sundays.", "Open every Sunday.", "https://a");
    Citation bad = new Citation("Free parking on site.", "No parking available.", "https://b");
    ClaimAnnotator annotator = annotatorReturning(List.of(
        new Verdict(good, Outcome.SUPPORTS, 0.9),
        new Verdict(bad, Outcome.CONTRADICTS, 0.9)));

    String out = annotator.annotate(bot(), "Open Sundays. Free parking on site.",
        List.of(good, bad));

    assertThat(out).contains("Free parking on site.");
    // The footer lists only what was flagged — the confirmed claim gets no bullet of its own.
    assertThat(out.substring(out.indexOf("⚠️"))).doesNotContain("Open every Sunday");
  }

  @Test
  void sendsUnannotatedWhenVerificationThrows() {
    ClaimAnnotator annotator = new ClaimAnnotator(citations -> {
      throw new RuntimeException("TypeSafe unreachable");
    });
    Citation c = new Citation("A claim.", "A quote.", "https://x");

    String out = annotator.annotate(bot(), "A claim.", List.of(c));

    assertThat(out).isEqualTo("A claim.");
  }

  @Test
  void returnsBlankOrNullReplyUnchangedWithoutCallingTheVerifier() {
    ClaimAnnotator annotator = new ClaimAnnotator(citations -> {
      throw new AssertionError("verify() must not be called for a blank reply");
    });
    Citation c = new Citation("claim", "quote", "https://x");

    assertThat(annotator.annotate(bot(), "", List.of(c))).isEmpty();
    assertThat(annotator.annotate(bot(), null, List.of(c))).isNull();
  }
}
