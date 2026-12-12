package com.expressai.application.service;

import com.expressai.application.port.in.RecordVoiceCallUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.VoiceCallRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.VoiceCall;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.VoiceCallId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Records a finished voice call and appends a bubble to its conversation thread — the owner
 *  reads WhatsApp, not a call log, so without that bubble a completed call leaves no trace the
 *  owner would ever see. Read/write of the call record only: no transactional or commercial
 *  behaviour (no checkout, no order mutation) lives here.
 *
 *  <p>Resolves the conversation two ways: the normal path (the agent already has a
 *  {@code conversationId} from a successful {@code /session} call) and the fallback path (the
 *  agent has none, because {@code /session} itself failed) — see {@link Command} and
 *  {@link #resolveConversation}. */
@Service
public final class RecordVoiceCallService implements RecordVoiceCallUseCase {

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final VoiceCallRepository voiceCalls;
  private final IdGenerator ids;
  private final Clock clock;

  public RecordVoiceCallService(
      BotRepository bots,
      ConversationRepository conversations,
      VoiceCallRepository voiceCalls,
      IdGenerator ids,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots);
    this.conversations = Objects.requireNonNull(conversations);
    this.voiceCalls = Objects.requireNonNull(voiceCalls);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public void record(Command command) {
    requireExactlyOneConversationSource(command);

    // The write-back is a teardown call from a network client — retries are the normal case, not
    // the exception. Recognising one by externalCallId and treating it as a no-op is what keeps a
    // retry from inserting a second voice_calls row and a second customer-visible bubble; the
    // client gets the same success it got (or would have gotten) the first time. externalCallId
    // is the sole trust anchor for that decision, so a "retry" that actually carries a different
    // conversationId is not trusted silently — see requireSameConversation.
    Optional<VoiceCall> alreadyRecorded = voiceCalls.findByExternalCallId(command.externalCallId());
    if (alreadyRecorded.isPresent()) {
      requireSameConversation(alreadyRecorded.get(), command);
      return;
    }

    Conversation conversation = resolveConversation(command);

    VoiceCall call = VoiceCall.record(
        VoiceCallId.of(ids.newId()),
        conversation.botId(),
        conversation.id(),
        command.externalCallId(),
        command.direction(),
        command.outcome(),
        command.startedAt(),
        command.endedAt(),
        command.durationSeconds(),
        command.transcript(),
        command.summary(),
        clock.now(),
        command.paidBy());

    try {
      voiceCalls.save(call);
    } catch (RuntimeException raceLoss) {
      // Two concurrent write-backs for the same externalCallId can both pass the check above and
      // then race on the DB's unique constraint; the loser's insert fails here — in production
      // this surfaces as a DataIntegrityViolationException from the real adapter, since this is
      // check-then-act with no shared transaction across the two repository calls. Re-reading is
      // cheap and correct: by the time our insert failed, the winner's row — and its bubble — are
      // already in place, so this must resolve to the same successful no-op as a sequential retry,
      // not an unhandled 500. If the re-read still finds nothing, this wasn't a race at all;
      // rethrow the original failure rather than mask a real error.
      VoiceCall winner = voiceCalls.findByExternalCallId(command.externalCallId())
          .orElseThrow(() -> raceLoss);
      requireSameConversation(winner, command);
      return;
    }

    String bubble = "📞 Llamada de voz (" + command.durationSeconds() + "s)"
        + (command.summary() == null || command.summary().isBlank()
            ? "" : " — " + command.summary());
    // The bubble must sort where the call actually happened in the thread, not where the
    // write-back happened to land: JpaMessageRepository orders messages by createdAt, so a
    // delayed or retried write-back stamped with clock.now() would display the call out of order
    // against WhatsApp messages the customer sent while it was in flight. Fall back to startedAt
    // only for the (currently hypothetical) case of a record with no endedAt at all.
    Instant bubbleAt = command.endedAt() != null ? command.endedAt() : command.startedAt();
    conversation.appendAssistantMessage(MessageId.of(ids.newId()), bubble, bubbleAt,
        com.expressai.domain.enums.MessageOrigin.CALL_LOG);
    conversations.save(conversation);
  }

  /** externalCallId is the sole trust anchor a retry is recognised by; a "retry" that actually
   *  carries a different conversationId must not be silently accepted as the same call — that
   *  would be trusting unverified input from the same untrusted boundary Task 2 already flagged
   *  (see BuildVoiceSessionContextService's caller-number validation). Rejecting loudly here
   *  mirrors the unknown-conversationId guard above: a mismatch is a data-integrity concern, not a
   *  benign retry, and must never be silently ignored.
   *
   *  <p>Only checked when the retry itself claims an explicit {@code conversationId} — a retry
   *  using the {@code (called, caller)} shape makes no such claim, so there is nothing to
   *  cross-check against; the fact that {@code externalCallId} was already found is itself
   *  sufficient to treat it as the same no-op retry. */
  private static void requireSameConversation(VoiceCall recorded, Command command) {
    if (command.conversationId() == null || command.conversationId().isBlank()) {
      return;
    }
    if (!recorded.conversationId().value().equals(command.conversationId())) {
      throw new IllegalArgumentException(
          "externalCallId " + command.externalCallId() + " is already recorded against "
              + "conversation " + recorded.conversationId().value() + ", not "
              + command.conversationId());
    }
  }

  /** Exactly one of the two ways to identify which conversation this call belongs to must be
   *  supplied — never both (ambiguous: which one wins?) and never neither (nothing to record
   *  against). See {@link Command}'s javadoc for why the second shape exists. */
  private static void requireExactlyOneConversationSource(Command command) {
    boolean hasConversationId =
        command.conversationId() != null && !command.conversationId().isBlank();
    boolean hasNumbers = command.calledNumberE164() != null && !command.calledNumberE164().isBlank()
        && command.callerE164() != null && !command.callerE164().isBlank();
    if (hasConversationId == hasNumbers) {
      throw new IllegalArgumentException(
          "exactly one of conversationId or (calledNumberE164, callerE164) is required");
    }
  }

  /** Normal path: the agent already resolved a conversation via {@code /session} and is passing
   *  its id straight through — an unknown id fails loudly (see the class javadoc).
   *
   *  <p>Fallback path: {@code /session} itself failed, so the agent never got a
   *  {@code conversationId} — resolves one the same way {@code BuildVoiceSessionContextService}
   *  does (find the bot by number, get-or-create the conversation), deliberately <b>without</b>
   *  its {@code VOICE_CALLS} capability check: a bot that refused to serve the call for lacking
   *  the capability still had a customer call it, and losing that contact silently is exactly the
   *  failure this fallback exists to close. A called number that resolves to no bot at all has
   *  nothing to attach a record to and is rejected the same as an unknown {@code conversationId} —
   *  that residual gap is accepted, the same way a fully-unreachable backend is: there is no
   *  correct botId to invent. */
  private Conversation resolveConversation(Command command) {
    if (command.conversationId() != null && !command.conversationId().isBlank()) {
      return conversations.findById(ConversationId.of(command.conversationId()))
          .orElseThrow(() -> new IllegalArgumentException(
              "no conversation " + command.conversationId()));
    }

    Bot bot = bots.findByWhatsappNumber(command.calledNumberE164())
        .orElseThrow(() -> new IllegalArgumentException(
            "no bot for number " + command.calledNumberE164()));
    WhatsappJid jid = WhatsappJid.of(
        BuildVoiceSessionContextService.requireCallerDigits(command.callerE164())
            + "@s.whatsapp.net");
    return BuildVoiceSessionContextService.getOrCreateConversation(
        conversations, ids, bot.id(), jid, clock.now());
  }
}
