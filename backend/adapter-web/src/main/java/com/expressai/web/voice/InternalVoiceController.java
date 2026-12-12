package com.expressai.web.voice;

import com.expressai.application.port.in.BuildVoiceSessionContextUseCase;
import com.expressai.application.port.in.BuildVoiceSessionContextUseCase.CatalogItem;
import com.expressai.application.port.in.BuildVoiceSessionContextUseCase.VoiceSessionContext;
import com.expressai.application.port.in.GetVoiceOrderStatusUseCase;
import com.expressai.application.port.in.GetVoiceOrderStatusUseCase.VoiceOrderStatus;
import com.expressai.application.port.in.PlaceVoiceOrderUseCase;
import com.expressai.application.port.in.PlaceVoiceOrderUseCase.Fulfilment;
import com.expressai.application.port.in.PlaceVoiceOrderUseCase.Line;
import com.expressai.application.port.in.PlaceVoiceOrderUseCase.Mode;
import com.expressai.application.port.in.PlaceVoiceOrderUseCase.VoiceOrderPlaced;
import com.expressai.application.port.in.RecordVoiceCallUseCase;
import com.expressai.application.port.in.RequestHumanHandoffUseCase;
import com.expressai.application.port.in.ScheduleReminderUseCase;
import com.expressai.application.port.in.ScheduleReminderUseCase.Rejected;
import com.expressai.application.port.in.ScheduleReminderUseCase.Scheduled;
import com.expressai.domain.enums.PaidBy;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Internal-only endpoints the voice-call agent hits: {@code /session} at the start of every
 *  inbound call to learn which bot it is answering as, and {@code /calls} once the call ends to
 *  write back what happened. Authorized on the platform-to-platform internal token (see
 *  {@code WebSecurityConfig}) rather than a user session — the voice agent is not a user. */
@RestController
@RequestMapping("/api/internal/voice")
public class InternalVoiceController {

  private final BuildVoiceSessionContextUseCase buildContext;
  private final RecordVoiceCallUseCase recordCall;
  private final RequestHumanHandoffUseCase handoff;
  private final PlaceVoiceOrderUseCase placeOrder;
  private final GetVoiceOrderStatusUseCase orderStatus;
  private final ScheduleReminderUseCase scheduleReminder;

  public InternalVoiceController(
      BuildVoiceSessionContextUseCase buildContext,
      RecordVoiceCallUseCase recordCall,
      RequestHumanHandoffUseCase handoff,
      PlaceVoiceOrderUseCase placeOrder,
      GetVoiceOrderStatusUseCase orderStatus,
      ScheduleReminderUseCase scheduleReminder) {
    this.buildContext = buildContext;
    this.recordCall = recordCall;
    this.handoff = handoff;
    this.placeOrder = placeOrder;
    this.orderStatus = orderStatus;
    this.scheduleReminder = scheduleReminder;
  }

  @GetMapping("/session")
  public VoiceSessionResponse session(
      @RequestParam("called") String called,
      @RequestParam("caller") String caller) {
    VoiceSessionContext ctx = buildContext.build(
        new BuildVoiceSessionContextUseCase.Command(called, caller));
    return VoiceSessionResponse.from(ctx);
  }

  @PostMapping("/calls")
  @ResponseStatus(HttpStatus.CREATED)
  public void record(@Valid @RequestBody RecordVoiceCallRequest request) {
    recordCall.record(request.toCommand());
  }

  /** Called by the voice agent mid-call when the caller needs a human — the phone counterpart of
   *  the {@code request_human_handoff} chat tool. Pauses the bot on this thread and traces the
   *  reason so the owner sees it the next time they open the conversation. */
  @PostMapping("/handoff")
  public void handoff(@Valid @RequestBody HandoffRequest request) {
    handoff.request(new RequestHumanHandoffUseCase.Command(
        request.conversationId(), request.reason(), "VOICE"));
  }

  /** Closes an order the agent assembled during the call. The response deliberately carries no
   *  payment URL — see {@link PlaceVoiceOrderUseCase}'s class javadoc, the property the whole
   *  voice-ordering design rests on. */
  @PostMapping("/checkout")
  public VoiceOrderResponse checkout(@Valid @RequestBody PlaceVoiceOrderRequest request) {
    return VoiceOrderResponse.from(placeOrder.place(request.toCommand()));
  }

  /** Polled by the agent, mid-call, after {@code /checkout} hands off — the customer is still on
   *  the line waiting to hear whether their payment landed. An unknown {@code paymentId} is
   *  rejected (400, via {@code RestExceptionHandler}'s {@code IllegalArgumentException} mapping)
   *  rather than reported as unpaid: see {@link GetVoiceOrderStatusUseCase}'s class javadoc. */
  @GetMapping("/orders/{paymentId}")
  public VoiceOrderStatusResponse orderStatus(@PathVariable String paymentId) {
    return VoiceOrderStatusResponse.from(orderStatus.status(paymentId));
  }

  /** Called by the voice agent mid-call when the caller wants to be reminded of something later
   *  — the phone counterpart of the {@code set_oneshot_reminder} chat tool, and the fix for the
   *  gap a real call exposed: the agent had promised this on the phone with no capability behind
   *  it. {@link ScheduleReminderUseCase} carries the actual rule set (reminders-enabled gate,
   *  timezone, menu-dish resolution, the future-only and 30-day-cap checks) — shared, not
   *  duplicated, with the chat tool's handler. A {@link Rejected} outcome is translated into an
   *  exception ({@link RestExceptionHandler} maps it to 4xx/409) rather than a fabricated 200: the
   *  tool description tells the model the 30-day/future-only rules so it self-checks before
   *  calling, but a violation that still reaches here must be a real refusal. */
  @PostMapping("/reminders")
  public VoiceReminderResponse scheduleReminder(@Valid @RequestBody ScheduleReminderRequest request) {
    ScheduleReminderUseCase.Result result = scheduleReminder.schedule(request.toCommand());
    if (result instanceof Scheduled scheduled) {
      return VoiceReminderResponse.from(scheduled);
    }
    throw rejectionException((Rejected) result);
  }

  private static RuntimeException rejectionException(Rejected rejected) {
    return switch (rejected.reason()) {
      // Not a validation problem — a state the request is correct about but the bot's own
      // configuration refuses; mirrors PlaceVoiceOrderService's IllegalStateException("bot is on
      // vacation"), same 409 shape via RestExceptionHandler.
      case REMINDERS_DISABLED ->
          new IllegalStateException("reminders are not enabled for this bot");
      case MISSING_FIRE_AT -> new IllegalArgumentException("fireAtIso is required");
      case MISSING_INSTRUCTION -> new IllegalArgumentException("instruction is required");
      case INVALID_FIRE_AT_FORMAT -> new IllegalArgumentException(
          "fireAtIso must be an ISO local datetime (YYYY-MM-DDTHH:MM), no timezone offset");
      case MENU_DISH_NOT_FOUND -> new IllegalArgumentException(
          "\"" + rejected.detail() + "\" is not on the weekly menu within the next 30 days");
      case NOT_IN_FUTURE -> new IllegalArgumentException("fireAtIso must be in the future");
      case TOO_FAR_OUT -> new IllegalArgumentException("fireAtIso is more than 30 days away");
    };
  }

  record VoiceSessionResponse(
      String botId,
      String conversationId,
      String instructions,
      String greetingInstruction,
      String voiceInstructions,
      String backendInstructions,
      String language,
      boolean onVacation,
      boolean transferAvailable,
      boolean remindersEnabled,
      List<CatalogItem> catalog,
      // The key the call's OpenAI models run on (the owner's when they have one) and whose it is.
      // Internal endpoint behind the shared-secret token; the agent must never log either.
      String openaiApiKey,
      String paidBy) {

    static VoiceSessionResponse from(VoiceSessionContext c) {
      return new VoiceSessionResponse(c.botId(), c.conversationId(), c.instructions(),
          c.greetingInstruction(), c.voiceInstructions(), c.backendInstructions(), c.language(),
          c.onVacation(), c.transferAvailable(), c.remindersEnabled(), c.catalog(),
          c.openaiApiKey(), c.paidBy().name());
    }

    /** Keeps the key out of any log line that prints the response. */
    @Override
    public String toString() {
      return "VoiceSessionResponse[botId=" + botId + ", conversationId=" + conversationId
          + ", paidBy=" + paidBy + "]";
    }
  }

  /** Bean-validated at the boundary rather than trusting the voice agent's payload — the same
   *  lesson Task 2 applied to the caller number: an untrusted process should never be able to
   *  smuggle a blank/missing field straight into a domain constructor. {@code transcript} and
   *  {@code summary} are intentionally unvalidated: an empty transcript (no-answer calls) and a
   *  missing summary are both legitimate.
   *
   *  <p>{@code conversationId} is no longer {@code @NotBlank}: when the agent's earlier
   *  {@code /session} call failed, it never got one, and {@code called}/{@code caller} are the
   *  alternative way to identify the conversation (see {@code RecordVoiceCallUseCase.Command}).
   *  Exactly one of the two shapes is required — checked in {@link #toCommand()}, not via bean
   *  validation, so it still rejects before {@code recordCall.record(...)} is ever called, the
   *  same boundary guarantee the old {@code @NotBlank} gave. */
  record RecordVoiceCallRequest(
      String conversationId,
      // Digits only, no '+' — the same shape /session's own query params require. Both required
      // together, and only meaningful when conversationId is absent.
      String called,
      String caller,
      // The LiveKit call id (SCL_...) — the dedupe key that turns a retried write-back into a
      // no-op instead of a duplicate row and a duplicate customer-visible bubble.
      @NotBlank String externalCallId,
      @NotBlank String direction,
      @NotBlank String outcome,
      @NotNull Instant startedAt,
      @NotNull Instant endedAt,
      int durationSeconds,
      String transcript,
      String summary,
      // What /session said paid for the call (PLATFORM or OWNER); absent from older agents, which
      // always ran on the platform's key.
      PaidBy paidBy) {

    RecordVoiceCallUseCase.Command toCommand() {
      boolean hasConversationId = conversationId != null && !conversationId.isBlank();
      boolean hasNumbers = called != null && !called.isBlank() && caller != null && !caller.isBlank();
      if (hasConversationId == hasNumbers) {
        throw new IllegalArgumentException(
            "exactly one of conversationId or (called, caller) is required");
      }
      return new RecordVoiceCallUseCase.Command(
          conversationId, called, caller, externalCallId, direction, outcome, startedAt, endedAt,
          durationSeconds, transcript == null ? "" : transcript, summary, paidBy);
    }
  }

  /** Bean-validated for the same reason as {@link RecordVoiceCallRequest}: the voice agent is an
   *  untrusted process boundary, and a blank reason would defeat the whole point of the trace the
   *  owner is meant to read. */
  record HandoffRequest(@NotBlank String conversationId, @NotBlank String reason) {}

  /** Bean-validated at the boundary, same lesson as every other endpoint here: the voice agent is
   *  an untrusted process, so a blank field must fail before it ever reaches {@link
   *  ScheduleReminderUseCase}. {@code menuDish} is intentionally unvalidated — omitted (null) for
   *  every reminder that isn't tied to a weekly-menu dish. */
  record ScheduleReminderRequest(
      @NotBlank String conversationId,
      @NotBlank String fireAtIso,
      @NotBlank String instruction,
      String menuDish) {

    ScheduleReminderUseCase.Command toCommand() {
      return new ScheduleReminderUseCase.Command(conversationId, fireAtIso, instruction, menuDish);
    }
  }

  /** Spoken-safe by construction: only the date and time the agent needs to confirm aloud — never
   *  the internal reminder id, and never a URL (there isn't one for a reminder, but the same
   *  discipline as {@link VoiceOrderResponse}/{@link VoiceOrderStatusResponse} applies). */
  record VoiceReminderResponse(String date, String time) {

    static VoiceReminderResponse from(Scheduled scheduled) {
      ZonedDateTime local = scheduled.fireAt().atZone(scheduled.zone());
      return new VoiceReminderResponse(
          local.toLocalDate().toString(),
          String.format(Locale.ROOT, "%02d:%02d", local.getHour(), local.getMinute()));
    }
  }

  /** Bean-validated at the boundary, same lesson as every other endpoint here: the agent is an
   *  untrusted process, so a blank conversationId or an empty/malformed line list must fail before
   *  it ever reaches {@link PlaceVoiceOrderUseCase}. Notably absent: any price field — the agent
   *  supplies only what it heard (retailer id, quantity), never what it costs.
   *
   *  <p>{@code clientOrderId} is the agent's own idempotency key — generated once per order
   *  attempt and resent unchanged on retry — required for the same reason
   *  {@code RecordVoiceCallRequest#externalCallId} is: a retried POST (a network timeout, an
   *  agent-side reconnect mid-call) must be a no-op, never a second Stripe checkout. */
  record PlaceVoiceOrderRequest(
      @NotBlank String conversationId,
      @NotEmpty List<@Valid LineRequest> lines,
      @NotNull @Valid FulfilmentRequest fulfilment,
      String note,
      @NotBlank String clientOrderId) {

    PlaceVoiceOrderUseCase.Command toCommand() {
      return new PlaceVoiceOrderUseCase.Command(
          conversationId,
          lines.stream().map(l -> new Line(l.sellableId(), l.quantity())).toList(),
          new Fulfilment(fulfilment.mode(), fulfilment.address()),
          note,
          clientOrderId);
    }
  }

  /** {@code sellableId} is the Meta retailer id; the field name is the wire contract with
   *  {@code voice/agent.py}. */
  record LineRequest(@NotBlank String sellableId, @Positive long quantity) {}

  record FulfilmentRequest(@NotNull Mode mode, String address) {}

  /** No URL field, on purpose — see {@link PlaceVoiceOrderUseCase}'s class javadoc. */
  record VoiceOrderResponse(
      String paymentId, int itemCount, long totalMinor, String currency, boolean sentToWhatsapp) {

    static VoiceOrderResponse from(VoiceOrderPlaced p) {
      return new VoiceOrderResponse(
          p.paymentId(), p.itemCount(), p.totalMinor(), p.currency(), p.sentToWhatsapp());
    }
  }

  /** {@code status} is the raw {@link com.expressai.domain.enums.PaymentStatus} name, for an agent
   *  that wants more than the yes/no {@code paid} flag. No URL field, same reason as {@link
   *  VoiceOrderResponse}. */
  record VoiceOrderStatusResponse(String paymentId, String status, boolean paid) {

    static VoiceOrderStatusResponse from(VoiceOrderStatus s) {
      return new VoiceOrderStatusResponse(s.paymentId(), s.status().name(), s.paid());
    }
  }
}
