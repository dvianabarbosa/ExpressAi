package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.RecordVoiceCallUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.VoiceCallRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.VoiceCall;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.id.VoiceCallId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class RecordVoiceCallServiceTest {

  // Deliberately far from any startedAt/endedAt used below: if the bubble timestamp regressed to
  // clock.now(), the ordering tests below would fail on this value leaking into the message.
  private static final Instant NOW = Instant.parse("2026-08-06T12:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final String CALLED = "34600000091";
  private static final String CALLER = "34600000092";

  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private VoiceCallRepository voiceCalls;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private RecordVoiceCallService service() {
    return new RecordVoiceCallService(bots, conversations, voiceCalls, ids, clock);
  }

  private static Conversation existingConversation() {
    return Conversation.start(
        ConversationId.of("conv-1"), BOT_ID,
        WhatsappJid.of(CALLER + "@s.whatsapp.net"), Instant.parse("2026-08-01T00:00:00Z"));
  }

  private static Bot botWithoutVoiceCapability() {
    // Deliberately NOT given Bot.CAPABILITY_VOICE_CALLS: the resolve-by-number path must still
    // find it and record against it — see resolvesByNumberEvenWhenTheBotHasNoVoiceCapability.
    Bot bot = Bot.create(BOT_ID, UserId.of("u-1"), "Bot", "personality", NOW);
    bot.setCapabilities(java.util.List.of(), NOW); // Bot.create grants it since 2026-10-15
    bot.attachWhatsappPhoneNumber("PNID_1", CALLED, NOW);
    return bot;
  }

  /** conversationId-shape command — the normal path, where the agent already resolved a
   *  conversation via a successful /session call. */
  private static Command byConversation(
      String conversationId, String externalCallId, String direction, String outcome,
      Instant startedAt, Instant endedAt, int durationSeconds, String transcript,
      String summary) {
    return new Command(conversationId, null, null, externalCallId, direction, outcome, startedAt,
        endedAt, durationSeconds, transcript, summary);
  }

  /** (called, caller)-shape command — the fallback path (F1), used when /session itself failed
   *  and the agent never received a conversationId. */
  private static Command byNumbers(
      String called, String caller, String externalCallId, String direction, String outcome,
      Instant startedAt, Instant endedAt, int durationSeconds, String transcript,
      String summary) {
    return new Command(null, called, caller, externalCallId, direction, outcome, startedAt,
        endedAt, durationSeconds, transcript, summary);
  }

  /** Stubs clock/ids/save lazily via lenient() since the rejection test never reaches them.
   *  {@code voiceCalls.save} echoes back whatever was submitted — the no-race, no-adapter-
   *  resolution path, i.e. what a real insert-that-just-worked returns. Tests exercising a race
   *  override this stub explicitly. */
  private void stubHappyPathCollaborators() {
    lenient().when(clock.now()).thenReturn(NOW);
    lenient().when(ids.newId()).thenReturn("id-1", "id-2", "id-3", "id-4");
    lenient().when(voiceCalls.save(ArgumentMatchers.any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void a_completed_call_is_stored_and_summarised_into_the_conversation() {
    stubHappyPathCollaborators();
    when(conversations.findById(ConversationId.of("conv-1")))
        .thenReturn(Optional.of(existingConversation()));

    service().record(byConversation("conv-1", "SCL_call-1", "INBOUND", "COMPLETED",
        Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:01:30Z"),
        90, "cliente: hola\nagente: buenos días", "Preguntó por la carta"));

    ArgumentCaptor<VoiceCall> callCaptor = ArgumentCaptor.forClass(VoiceCall.class);
    verify(voiceCalls).save(callCaptor.capture());
    VoiceCall stored = callCaptor.getValue();
    assertThat(stored.durationSeconds()).isEqualTo(90);
    assertThat(stored.outcome()).isEqualTo("COMPLETED");
    assertThat(stored.externalCallId()).isEqualTo("SCL_call-1");

    // The owner reads WhatsApp, not a call log — the call must appear in the thread.
    ArgumentCaptor<Conversation> convCaptor = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(convCaptor.capture());
    List<Message> messages = convCaptor.getValue().messages();
    Message last = messages.get(messages.size() - 1);
    assertThat(last.content()).contains("Llamada");
    assertThat(last.content()).contains("Preguntó por la carta");
  }

  @Test
  void a_call_is_recorded_as_paid_by_whoever_the_session_said_and_the_platform_when_it_said_nothing() {
    stubHappyPathCollaborators();
    when(conversations.findById(ConversationId.of("conv-1")))
        .thenReturn(Optional.of(existingConversation()));
    Instant start = Instant.parse("2026-08-06T09:00:00Z");
    Instant end = Instant.parse("2026-08-06T09:01:30Z");

    service().record(new Command("conv-1", null, null, "SCL_owner", "INBOUND", "COMPLETED",
        start, end, 90, "", null, com.expressai.domain.enums.PaidBy.OWNER));
    service().record(byConversation("conv-1", "SCL_old-agent", "INBOUND", "COMPLETED",
        start, end, 90, "", null));

    ArgumentCaptor<VoiceCall> callCaptor = ArgumentCaptor.forClass(VoiceCall.class);
    verify(voiceCalls, times(2)).save(callCaptor.capture());
    assertThat(callCaptor.getAllValues().get(0).paidBy())
        .isEqualTo(com.expressai.domain.enums.PaidBy.OWNER);
    assertThat(callCaptor.getAllValues().get(1).paidBy())
        .isEqualTo(com.expressai.domain.enums.PaidBy.PLATFORM);
  }

  @Test
  void the_bubble_is_timestamped_at_the_calls_endedAt_not_the_write_backs_arrival_time() {
    // F1: JpaMessageRepository sorts messages by createdAt, so a delayed or retried write-back
    // stamped with clock.now() (NOW, set far in the future above) would display the call out of
    // order against WhatsApp messages sent while it was in flight. The bubble must carry the
    // call's own endedAt instead.
    stubHappyPathCollaborators();
    when(conversations.findById(ConversationId.of("conv-1")))
        .thenReturn(Optional.of(existingConversation()));
    Instant endedAt = Instant.parse("2026-08-06T09:01:30Z");

    service().record(byConversation("conv-1", "SCL_call-2", "INBOUND", "COMPLETED",
        Instant.parse("2026-08-06T09:00:00Z"), endedAt, 90, "hola", "resumen"));

    ArgumentCaptor<Conversation> convCaptor = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(convCaptor.capture());
    List<Message> messages = convCaptor.getValue().messages();
    Message last = messages.get(messages.size() - 1);
    assertThat(last.createdAt()).isEqualTo(endedAt);
    assertThat(last.createdAt()).isNotEqualTo(NOW);
  }

  @Test
  void the_bubble_falls_back_to_startedAt_when_endedAt_is_absent() {
    stubHappyPathCollaborators();
    when(conversations.findById(ConversationId.of("conv-1")))
        .thenReturn(Optional.of(existingConversation()));
    Instant startedAt = Instant.parse("2026-08-06T09:00:00Z");

    service().record(byConversation("conv-1", "SCL_call-3", "INBOUND", "NO_ANSWER",
        startedAt, null, 0, "", null));

    ArgumentCaptor<Conversation> convCaptor = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(convCaptor.capture());
    List<Message> messages = convCaptor.getValue().messages();
    assertThat(messages.get(messages.size() - 1).createdAt()).isEqualTo(startedAt);
  }

  @Test
  void an_unanswered_call_is_still_recorded() {
    stubHappyPathCollaborators();
    when(conversations.findById(ConversationId.of("conv-1")))
        .thenReturn(Optional.of(existingConversation()));

    service().record(byConversation("conv-1", "SCL_call-4", "INBOUND", "NO_ANSWER",
        Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:00:20Z"),
        0, "", null));

    ArgumentCaptor<VoiceCall> callCaptor = ArgumentCaptor.forClass(VoiceCall.class);
    verify(voiceCalls).save(callCaptor.capture());
    assertThat(callCaptor.getValue().outcome()).isEqualTo("NO_ANSWER");
  }

  @Test
  void an_unknown_conversation_is_rejected_rather_than_silently_dropped() {
    when(conversations.findById(ConversationId.of("nope"))).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service().record(byConversation("nope", "SCL_call-5", "INBOUND",
        "COMPLETED", Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:00:10Z"),
        10, "x", "y")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void a_first_write_back_is_recorded_and_a_retry_with_the_same_external_call_id_is_a_no_op() {
    // F2: the endpoint is a teardown write-back from a network client — retries are the normal
    // case. A retry must not error, and must not double-insert the row or double-post the bubble.
    stubHappyPathCollaborators();
    when(conversations.findById(ConversationId.of("conv-1")))
        .thenReturn(Optional.of(existingConversation()));
    // First lookup (the original write) finds nothing; the retry's lookup finds the row the
    // first write just saved.
    when(voiceCalls.findByExternalCallId("SCL_retried"))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(VoiceCall.record(
            VoiceCallId.of("id-1"), BOT_ID, ConversationId.of("conv-1"),
            "SCL_retried", "INBOUND", "COMPLETED",
            Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:01:30Z"),
            90, "hola", "resumen", NOW)));
    Command command = byConversation("conv-1", "SCL_retried", "INBOUND", "COMPLETED",
        Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:01:30Z"),
        90, "hola", "resumen");

    service().record(command);
    service().record(command);

    // Exactly one insert and one bubble across both calls — the retry did nothing.
    verify(voiceCalls, times(1)).save(ArgumentMatchers.any());
    verify(conversations, times(1)).save(ArgumentMatchers.any());
  }

  @Test
  void a_retry_with_a_different_conversationId_under_the_same_external_call_id_is_rejected() {
    // F2b: externalCallId is the sole trust anchor a retry is recognised by. A "retry" that
    // actually carries a mismatched conversationId must not be silently accepted as the same call.
    VoiceCall recordedUnderConv1 = VoiceCall.record(
        VoiceCallId.of("id-existing"), BOT_ID, ConversationId.of("conv-1"),
        "SCL_mismatch", "INBOUND", "COMPLETED",
        Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:01:30Z"),
        90, "hola", "resumen", NOW);
    when(voiceCalls.findByExternalCallId("SCL_mismatch"))
        .thenReturn(Optional.of(recordedUnderConv1));

    assertThatThrownBy(() -> service().record(byConversation("conv-2", "SCL_mismatch", "INBOUND",
        "COMPLETED", Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:01:30Z"),
        90, "hola", "resumen")))
        .isInstanceOf(IllegalArgumentException.class);
    verify(conversations, never()).save(ArgumentMatchers.any());
  }

  @Test
  void a_concurrent_insert_race_on_the_external_call_id_unique_constraint_resolves_to_a_no_op() {
    // F2a: two retries arriving simultaneously can both pass the findByExternalCallId check above
    // and then race on the DB's unique constraint. The loser's save() throws — in production this
    // is a DataIntegrityViolationException from the real adapter — and the service must recover to
    // the same successful no-op as a sequential retry: no exception escapes, and no second bubble
    // is appended (the winner already appended one).
    stubHappyPathCollaborators();
    when(conversations.findById(ConversationId.of("conv-1")))
        .thenReturn(Optional.of(existingConversation()));
    VoiceCall winnersRow = VoiceCall.record(
        VoiceCallId.of("id-winner"), BOT_ID, ConversationId.of("conv-1"),
        "SCL_race", "INBOUND", "COMPLETED",
        Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:01:30Z"),
        90, "hola", "resumen", NOW);
    // First lookup (the pre-check) finds nothing — this call believes it is the first write.
    // Second lookup (after the losing insert) finds the winner's row.
    when(voiceCalls.findByExternalCallId("SCL_race"))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(winnersRow));
    when(voiceCalls.save(ArgumentMatchers.any()))
        .thenThrow(new DataIntegrityViolationException(
            "duplicate key value violates unique constraint \"voice_calls_external_call_id_key\""));

    service().record(byConversation("conv-1", "SCL_race", "INBOUND", "COMPLETED",
        Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:01:30Z"),
        90, "hola", "resumen"));

    // No exception escaped (the call above didn't throw), and no second bubble was appended.
    verify(conversations, never()).save(ArgumentMatchers.any());
  }

  // --- F1: resolve-by-(called, caller) when /session never handed the agent a conversationId ---

  @Test
  void resolves_by_number_and_creates_the_conversation_when_none_exists_yet() {
    stubHappyPathCollaborators();
    Bot bot = botWithoutVoiceCapability();
    when(bots.findByWhatsappNumber(CALLED)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(BOT_ID, WhatsappJid.of(CALLER + "@s.whatsapp.net")))
        .thenReturn(Optional.empty());
    when(conversations.save(ArgumentMatchers.any()))
        .thenAnswer(invocation -> invocation.getArgument(0));

    service().record(byNumbers(CALLED, CALLER, "SCL_no-session-1", "INBOUND", "FAILED",
        Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:00:05Z"),
        0, "", null));

    ArgumentCaptor<VoiceCall> callCaptor = ArgumentCaptor.forClass(VoiceCall.class);
    verify(voiceCalls).save(callCaptor.capture());
    assertThat(callCaptor.getValue().botId()).isEqualTo(BOT_ID);
    assertThat(callCaptor.getValue().outcome()).isEqualTo("FAILED");
    // A new conversation was created (no pre-existing thread) and saved twice: once by
    // getOrCreateConversation, once more to append the call bubble.
    verify(conversations, times(2)).save(ArgumentMatchers.any());
  }

  @Test
  void resolves_by_number_against_an_existing_conversation_without_creating_a_second_one() {
    stubHappyPathCollaborators();
    Bot bot = botWithoutVoiceCapability();
    when(bots.findByWhatsappNumber(CALLED)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(BOT_ID, WhatsappJid.of(CALLER + "@s.whatsapp.net")))
        .thenReturn(Optional.of(existingConversation()));

    service().record(byNumbers(CALLED, CALLER, "SCL_no-session-2", "INBOUND", "FAILED",
        Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:00:05Z"),
        0, "", null));

    ArgumentCaptor<VoiceCall> callCaptor = ArgumentCaptor.forClass(VoiceCall.class);
    verify(voiceCalls).save(callCaptor.capture());
    assertThat(callCaptor.getValue().conversationId()).isEqualTo(ConversationId.of("conv-1"));
    // No new conversation was created — the existing one is only saved once, for the bubble.
    verify(conversations, times(1)).save(ArgumentMatchers.any());
  }

  @Test
  void resolves_by_number_even_when_the_bot_has_no_voice_calls_capability() {
    // The whole point of F1: a bot that /session refused to serve (capability missing) still had
    // a customer call it, and that contact must not be lost.
    stubHappyPathCollaborators();
    Bot botMissingCapability = botWithoutVoiceCapability();
    assertThat(botMissingCapability.hasCapability(Bot.CAPABILITY_VOICE_CALLS)).isFalse();
    when(bots.findByWhatsappNumber(CALLED)).thenReturn(Optional.of(botMissingCapability));
    when(conversations.findByBotIdAndJid(BOT_ID, WhatsappJid.of(CALLER + "@s.whatsapp.net")))
        .thenReturn(Optional.of(existingConversation()));

    service().record(byNumbers(CALLED, CALLER, "SCL_no-capability", "INBOUND", "FAILED",
        Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:00:05Z"),
        0, "", null));

    verify(voiceCalls).save(ArgumentMatchers.any());
  }

  @Test
  void resolving_by_number_against_an_unknown_bot_is_rejected_the_same_as_an_unknown_conversation() {
    when(bots.findByWhatsappNumber(CALLED)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service().record(byNumbers(CALLED, CALLER, "SCL_unknown-bot",
        "INBOUND", "FAILED", Instant.parse("2026-08-06T09:00:00Z"),
        Instant.parse("2026-08-06T09:00:05Z"), 0, "", null)))
        .isInstanceOf(IllegalArgumentException.class);
    verify(voiceCalls, never()).save(ArgumentMatchers.any());
  }

  @Test
  void a_retry_by_number_with_a_known_external_call_id_is_a_no_op_without_re_resolving() {
    // A retry is recognised purely by externalCallId; the (called, caller) shape carries no
    // explicit conversationId to cross-check against; see requireSameConversation's javadoc.
    when(voiceCalls.findByExternalCallId("SCL_retried-by-number"))
        .thenReturn(Optional.of(VoiceCall.record(
            VoiceCallId.of("id-1"), BOT_ID, ConversationId.of("conv-1"),
            "SCL_retried-by-number", "INBOUND", "FAILED",
            Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:00:05Z"),
            0, "", null, NOW)));

    service().record(byNumbers(CALLED, CALLER, "SCL_retried-by-number", "INBOUND", "FAILED",
        Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:00:05Z"), 0, "",
        null));

    verify(bots, never()).findByWhatsappNumber(ArgumentMatchers.any());
    verify(voiceCalls, never()).save(ArgumentMatchers.any());
  }

  // --- exactly one of conversationId / (called, caller) ---

  @Test
  void a_command_with_neither_a_conversationId_nor_called_and_caller_is_rejected() {
    assertThatThrownBy(() -> service().record(new Command(
        null, null, null, "SCL_neither", "INBOUND", "FAILED",
        Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:00:05Z"), 0, "",
        null)))
        .isInstanceOf(IllegalArgumentException.class);
    verify(voiceCalls, never()).save(ArgumentMatchers.any());
  }

  @Test
  void a_command_with_both_a_conversationId_and_called_and_caller_is_rejected_as_ambiguous() {
    assertThatThrownBy(() -> service().record(new Command(
        "conv-1", CALLED, CALLER, "SCL_both", "INBOUND", "FAILED",
        Instant.parse("2026-08-06T09:00:00Z"), Instant.parse("2026-08-06T09:00:05Z"), 0, "",
        null)))
        .isInstanceOf(IllegalArgumentException.class);
    verify(voiceCalls, never()).save(ArgumentMatchers.any());
  }
}
