package com.expressai.application.port.out;

import com.expressai.domain.entity.Message;
import java.util.List;
import java.util.Map;

public interface OwnerAiGateway {
  Result process(Request request);

  /** CHAT: the owner is on the line, full toolset, turn budgets. TASK: a background task the
   *  owner delegated (spec 2026-09-09-owner-background-tasks): read-only toolset, larger web
   *  caps, the addendum prompt, no history. WAKE: the supervisor looking at what just happened
   *  with nobody asking: reads, levers and proposals only, no web, no history. */
  enum Mode { CHAT, TASK, WAKE }

  /** Provider-native state from the rounds already run this turn, opaque by design.
   *
   *  <p>The application layer carries it from one round to the next and never inspects it; only
   *  the gateway that produced it can read it. That opacity is the point: a previous round's
   *  answer is not something this layer can faithfully re-render. The first implementation tried
   *  — it replayed each round as prose ("Calling tool X" / "Result of X: …") and kept only the
   *  titles and URLs of what a web search had found. The model's own reasoning, its tool calls
   *  and the pages it had read were dropped, so round two was asked the same question holding a
   *  bare link list, and filled the gap by inventing addresses (prod, 2026-08-30). Whatever the
   *  provider said stays exactly as the provider said it. */
  interface Continuation {}

  /** @param botContext volatile, per-turn context (bot facts, automation catalog, clock) —
   *      emitted OUTSIDE the cached stable block.
   *  @param continuation state from the previous round of this turn, null on the first.
   *  @param outcomes results of the tool calls the previous round asked for, empty otherwise.
   *      Every {@link ToolCall} handed out must come back — a provider that sees a call with no
   *      result rejects the request.
   *  @param allowTools false on the final round: forces a text answer. */
  record Request(Mode mode, String botContext, List<Message> history, String userMessage,
      Continuation continuation, List<ToolOutcome> outcomes, boolean allowTools, boolean manager) {

    public Request(Mode mode, String botContext, List<Message> history, String userMessage,
        Continuation continuation, List<ToolOutcome> outcomes, boolean allowTools) {
      this(mode, botContext, history, userMessage, continuation, outcomes, allowTools, false);
    }

    public Request(String botContext, List<Message> history, String userMessage,
        Continuation continuation, List<ToolOutcome> outcomes, boolean allowTools) {
      this(Mode.CHAT, botContext, history, userMessage, continuation, outcomes, allowTools);
    }

    public Request(String botContext, List<Message> history, String userMessage,
        boolean allowTools) {
      this(Mode.CHAT, botContext, history, userMessage, null, List.of(), allowTools);
    }
  }

  /** @param id the provider's id for this call. It is what pairs the result back to the request;
   *      losing it means the next round cannot answer the call at all. */
  record ToolCall(String id, String name, Map<String, Object> args) {

    /** Convenience for callers that do not model ids — tests, and any single-round use. */
    public ToolCall(String name, Map<String, Object> args) {
      this(name + "-call", name, args);
    }
  }

  /** @param callId the {@link ToolCall#id} this answers.
   *  @param error true when the tool failed: reported as a failed result rather than hidden in
   *      prose, so the model can say so instead of guessing what the tool would have returned. */
  record ToolOutcome(String callId, String result, boolean error) {}

  /** One claim the model attributed to a page it read via {@code web_search}/{@code web_fetch},
   *  taken from the citations the provider itself attaches to a text block — previously
   *  discarded on the way to {@link Result#reply()}. {@code claim} is the model's own text for
   *  that block; {@code quote} is the source passage the provider says backs it; {@code url} is
   *  where it came from.
   *
   *  <p>This exists because a citation is not proof: the provider attaching one says only that
   *  the model READ that page while writing the claim, not that the page actually supports it.
   *  2026-08-30's fabricated prospect contacts happened with the faithful-replay fix already in
   *  place — the multi-round contract stops the model from losing evidence between rounds, it
   *  does not stop the model from mischaracterising evidence it truly has. {@code
   *  ClaimVerificationGateway} checks that independently before a reply reaches the owner. */
  record Citation(String claim, String quote, String url) {}

  /** @param paused the provider stopped mid-turn with work outstanding: there is no answer yet,
   *      so the turn must run another round rather than deliver an empty reply. The outstanding
   *      work lives in {@link #continuation()} and resumes there — it must never be restarted.
   *  @param truncated the answer hit the output ceiling and is cut off. A half-answer delivered
   *      as a whole one is how this agent lies; the caller must treat it as a failure.
   *  @param citations every citation attached to a text block in this round, terminal round or
   *      not. Callers only act on it from the terminal round — see {@code ClaimAnnotator}. */
  record Result(String reply, List<ToolCall> toolCalls, boolean paused, boolean truncated,
      Continuation continuation, List<Citation> citations) {

    public Result(String reply, List<ToolCall> toolCalls, boolean paused, boolean truncated,
        Continuation continuation) {
      this(reply, toolCalls, paused, truncated, continuation, List.of());
    }

    public Result(String reply, List<ToolCall> toolCalls) {
      this(reply, toolCalls, false, false, null, List.of());
    }
  }
}
