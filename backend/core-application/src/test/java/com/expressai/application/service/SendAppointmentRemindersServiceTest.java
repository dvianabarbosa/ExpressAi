package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.AppointmentRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.TemplateButtonActionRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Appointment;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.AppointmentStatus;
import com.expressai.domain.id.AppointmentId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SendAppointmentRemindersServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-16T06:00:00Z");
  private static final Instant EARLIER = NOW.minusSeconds(100_000);
  private static final UserId OWNER = UserId.of("owner-1");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final ConversationId CONV_ID = ConversationId.of("c1");
  private static final WhatsappJid JID = WhatsappJid.of("34600000091@s.whatsapp.net");

  @Mock private AppointmentRepository appointments;
  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private WhatsappGateway whatsapp;
  @Mock private AiGateway ai;
  @Mock private TemplateButtonActionRepository buttonActions;
  @Mock private com.expressai.application.port.out.ProcessedMessageStore processedMessages;
  @Mock private Clock clock;
  @Mock private IdGenerator ids;

  private SendAppointmentRemindersService service;

  @BeforeEach
  void setUp() {
    service = new SendAppointmentRemindersService(
        appointments, conversations, bots, whatsapp, ai, buttonActions, processedMessages,
        clock, ids);
    when(clock.now()).thenReturn(NOW);
  }

  private Bot bot(boolean withTemplate) {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "Personality", EARLIER);
    bot.attachWhatsappPhoneNumber("PNID_1", "+34999999999", EARLIER);
    bot.setCapabilities(List.of(Bot.CAPABILITY_APPOINTMENTS), EARLIER);
    bot.configureAppointmentReminders(
        true,
        null,
        withTemplate ? "recordatorio_cita" : null,
        withTemplate ? "es" : null,
        withTemplate
            ? List.of(
                Bot.TEMPLATE_PARAM_CUSTOMER_NAME,
                Bot.TEMPLATE_PARAM_APPOINTMENT_SUMMARY,
                Bot.TEMPLATE_PARAM_APPOINTMENT_WHEN)
            : List.of(),
        EARLIER);
    return bot;
  }

  private Appointment appointmentAt(Instant at) {
    return Appointment.create(
        AppointmentId.of("a1"), BOT_ID, CONV_ID, at, "Entrega de marmitas", EARLIER);
  }

  private Conversation conversation(boolean recentInbound) {
    Conversation convo = Conversation.start(CONV_ID, BOT_ID, JID, EARLIER);
    if (recentInbound) {
      convo.appendUserMessage(MessageId.of("in1"), "hola", NOW.minusSeconds(3600));
    }
    return convo;
  }

  private void prime(Bot bot, Conversation convo, Appointment appointment) {
    when(appointments.findScheduledWithin(any())).thenReturn(List.of(appointment));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(convo));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    lenient().when(ids.newId()).thenReturn("m1");
    lenient().when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(appointments.save(any())).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(buttonActions.findByBotIdAndTemplateName(any(), any())).thenReturn(List.of());
    lenient().when(ai.processMessage(any()))
        .thenReturn(new AiResult("¡Tu entrega es mañana!", List.of()));
    lenient().when(whatsapp.sendText(any(), any(), any())).thenReturn("wamid.x");
    lenient().when(whatsapp.sendTemplate(any(), any(), any())).thenReturn("wamid.t");
  }

  @Test
  void sendsTemplateOutsideThe24hWindowAndClaimsBeforeSending() {
    // Appointment in 20h = 02:00Z tomorrow = 04:00 on the bot's default clock (Europe/Madrid,
    // CEST), lead 24h → due now. The customer never messaged, so only the approved template may
    // go out.
    Appointment appointment = appointmentAt(NOW.plusSeconds(20 * 3600));
    Conversation target = conversation(false);
    prime(bot(true), target, appointment);

    service.run();

    ArgumentCaptor<WhatsappGateway.TemplateMessage> sent =
        ArgumentCaptor.forClass(WhatsappGateway.TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq("PNID_1"), eq(JID), sent.capture());
    assertThat(sent.getValue().name()).isEqualTo("recordatorio_cita");
    assertThat(sent.getValue().bodyParams()).containsExactly(
        "+34600000091", "Entrega de marmitas", "mañana a las 04:00");
    assertThat(appointment.status()).isEqualTo(AppointmentStatus.REMINDED);
    verify(ai, never()).processMessage(any());
      org.assertj.core.api.Assertions.assertThat(target.messages().get(target.messages().size() - 1).origin())
        .contains(com.expressai.domain.enums.MessageOrigin.BULK);
  }

  @Test
  void skipsWithoutConsumingWhenNotYetInsideTheLead() {
    // Appointment in 30h with a 24h lead → not due; nothing sent, row untouched.
    Appointment appointment = appointmentAt(NOW.plusSeconds(30 * 3600));
    prime(bot(true), conversation(false), appointment);

    service.run();

    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    verify(whatsapp, never()).sendText(any(), any(), any());
    verify(appointments, never()).save(any());
    assertThat(appointment.status()).isEqualTo(AppointmentStatus.SCHEDULED);
  }

  @Test
  void skipsWithoutConsumingWhenOutsideWindowAndNoTemplateConfigured() {
    // Free-form would be rejected by Meta; the reminder must stay pending so it still goes out
    // if the customer messages in before the appointment.
    Appointment appointment = appointmentAt(NOW.plusSeconds(20 * 3600));
    prime(bot(false), conversation(false), appointment);

    service.run();

    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    verify(whatsapp, never()).sendText(any(), any(), any());
    assertThat(appointment.status()).isEqualTo(AppointmentStatus.SCHEDULED);
  }

  @Test
  void sendsFreeFormAiTextInsideTheWindowWhenNoTemplateConfigured() {
    Appointment appointment = appointmentAt(NOW.plusSeconds(20 * 3600));
    Conversation target = conversation(true);
    prime(bot(false), target, appointment);

    service.run();

    verify(whatsapp).sendText(eq("PNID_1"), eq(JID), eq("¡Tu entrega es mañana!"));
    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    assertThat(appointment.status()).isEqualTo(AppointmentStatus.REMINDED);
      org.assertj.core.api.Assertions.assertThat(target.messages().get(target.messages().size() - 1).origin())
        .contains(com.expressai.domain.enums.MessageOrigin.BULK);
  }

  @Test
  void consumesPastDueAppointmentsSilently() {
    // The event already happened (e.g. downtime backlog): reminding now would be wrong.
    Appointment appointment = Appointment.rehydrate(
        AppointmentId.of("a1"), BOT_ID, CONV_ID, NOW.minusSeconds(3600),
        "Entrega de marmitas", AppointmentStatus.SCHEDULED, null, EARLIER, null);
    prime(bot(true), conversation(true), appointment);

    service.run();

    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    verify(whatsapp, never()).sendText(any(), any(), any());
    assertThat(appointment.status()).isEqualTo(AppointmentStatus.REMINDED);
  }

  @Test
  void aFailedTemplateSendStaysClaimedSoItNeverDoubleTexts() {
    Appointment appointment = appointmentAt(NOW.plusSeconds(20 * 3600));
    prime(bot(true), conversation(false), appointment);
    doThrow(new RuntimeException("boom"))
        .when(whatsapp).sendTemplate(any(), any(), any());

    service.run();

    assertThat(appointment.status()).isEqualTo(AppointmentStatus.REMINDED);
    verify(conversations).markMessageFailed(any(), any());
  }

  @Test
  void skipsBotsThatDisabledTheFeatureWithoutConsuming() {
    Bot bot = bot(true);
    bot.setAppointmentReminders(false, null, null, null, List.of(), EARLIER);
    Appointment appointment = appointmentAt(NOW.plusSeconds(20 * 3600));
    prime(bot, conversation(true), appointment);

    service.run();

    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    verify(whatsapp, never()).sendText(any(), any(), any());
    assertThat(appointment.status()).isEqualTo(AppointmentStatus.SCHEDULED);
  }
}
