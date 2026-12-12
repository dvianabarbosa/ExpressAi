package com.expressai.application.port.out;

import com.expressai.application.port.out.OwnerAiGateway.Citation;
import java.util.List;

/** Independent check on a citation the owner agent attributed to a page it read — a narrow,
 *  atomic judgment (does this quoted source support, contradict, or say nothing about that
 *  claim), not a second reasoning pass over the whole reply. Backed by TypeSafe's Jev: this is
 *  the shape a System One Choice model is for, sitting alongside the reasoning model rather than
 *  inside it, so a plausible-sounding but unsupported claim can be caught before the owner acts
 *  on it. See {@code ClaimAnnotator}, the one caller. */
public interface ClaimVerificationGateway {

  /** @return one verdict per citation, same order as given. A citation the implementation could
   *      not evaluate comes back {@link Outcome#UNSUPPORTED} at zero confidence rather than
   *      being dropped — a caller iterating both lists together must never have to guess which
   *      citation an answer belongs to. */
  List<Verdict> verify(List<Citation> citations);

  enum Outcome { SUPPORTS, CONTRADICTS, UNSUPPORTED }

  /** @param confidence Jev's confidence in {@code outcome}, 0..1, derived from how concentrated
   *      its answer distribution is — not a measure of the claim's truth. */
  record Verdict(Citation citation, Outcome outcome, double confidence) {

    /** Below this, treat the verdict as unverified regardless of {@code outcome}: the citation
     *  cookbook's own bar for routing an uncertain case to review instead of trusting it. */
    public static final double CONFIDENCE_FLOOR = 0.8;

    public boolean flagged() {
      return outcome != Outcome.SUPPORTS || confidence < CONFIDENCE_FLOOR;
    }
  }
}
