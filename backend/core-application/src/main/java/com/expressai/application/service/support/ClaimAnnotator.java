package com.expressai.application.service.support;

import com.expressai.application.port.out.ClaimVerificationGateway;
import com.expressai.application.port.out.ClaimVerificationGateway.Verdict;
import com.expressai.application.port.out.OwnerAiGateway.Citation;
import com.expressai.domain.entity.Bot;
import java.lang.System.Logger.Level;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** Flags an owner-facing reply's claims that {@link ClaimVerificationGateway} could not confirm
 *  from the source the model itself cited, instead of trusting a citation on faith. Runs on the
 *  terminal round of both the chat turn ({@code OwnerAgentService}) and a background task's
 *  report ({@code RunOwnerTaskService}) — the two places a reply reaches the owner.
 *
 *  <p>Appends a footer rather than editing inline: the model's own sentence is never silently
 *  rewritten, and matching a citation's quote back to a byte range inside already-generated
 *  prose is unreliable where a footer next to a short excerpt is not.
 *
 *  <p>Best-effort by design: a verifier outage must not block an otherwise-ready reply from
 *  reaching the owner, so a failed call is logged and the reply goes out unannotated — the same
 *  reasoning {@code OwnerAgentService.record} uses for the action-log write.
 *
 *  <p>Every run that actually calls the verifier logs an INFO line, success or not — the same
 *  "silence is evidence only when something is guaranteed to log" reasoning the voice agent's
 *  delegation tracing uses. Without it, a clean reply is indistinguishable from "nothing to
 *  check" and a broken TypeSafe key fails open with no operator-visible trace at all. */
@Component
public class ClaimAnnotator {

  private static final System.Logger log = System.getLogger(ClaimAnnotator.class.getName());

  private final ClaimVerificationGateway verifier;

  public ClaimAnnotator(ClaimVerificationGateway verifier) {
    this.verifier = Objects.requireNonNull(verifier);
  }

  /** @return {@code reply} unchanged when there is nothing to check or verification fails;
   *      otherwise {@code reply} with a footer listing every claim that came back contradicted,
   *      unsupported, or under the confidence floor. */
  public String annotate(Bot bot, String reply, List<Citation> citations) {
    if (reply == null || reply.isBlank() || citations == null || citations.isEmpty()) {
      return reply;
    }
    List<Verdict> verdicts;
    try {
      verdicts = verifier.verify(citations);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[claim-annotator] verification failed, sending unannotated", ex);
      return reply;
    }
    List<Verdict> flagged = verdicts.stream().filter(Verdict::flagged).toList();
    log.log(Level.INFO, "[claim-annotator] checked " + citations.size() + " citation(s), "
        + flagged.size() + " flagged");
    if (flagged.isEmpty()) {
      return reply;
    }
    StringBuilder out = new StringBuilder(reply);
    out.append('\n').append('\n').append(OwnerAgentToolkit.isEnglish(bot)
        ? "⚠️ Couldn't confirm from the source:"
        : "⚠️ No he podido confirmar en la fuente:");
    for (Verdict v : flagged) {
      out.append("\n• ").append(OwnerAgentToolkit.oneLine(v.citation().claim()));
    }
    return out.toString();
  }
}
