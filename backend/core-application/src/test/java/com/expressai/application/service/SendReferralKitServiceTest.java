package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.SendReferralKitUseCase.Command;
import com.expressai.application.port.in.SendReferralKitUseCase.Result;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SendReferralKitServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-06T12:00:00Z");
  private static final String PHONE_NUMBER_ID = "PNID_1";
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final UserId OWNER = UserId.of("u-1");
  private static final ConversationId CONV = ConversationId.of("c_a");
  private static final WhatsappJid JID = WhatsappJid.of("34600000001@s.whatsapp.net");

  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private WhatsappGateway whatsapp;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private SendReferralKitService service;

  @BeforeEach
  void setUp() {
    service = new SendReferralKitService(conversations, bots, whatsapp, ids, clock);
  }

  private Bot bot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "Friendly", NOW.minusSeconds(86400));
    bot.attachWhatsappPhoneNumber(PHONE_NUMBER_ID, "+34600000091", NOW.minusSeconds(86400));
    bot.setCapabilities(java.util.List.of(Bot.CAPABILITY_REFERRAL), NOW.minusSeconds(86400));
    bot.configureReferralCampaign(
        new com.expressai.domain.valuetype.ReferralCampaignSettings(
            true, 10, 10, 10, 25, "referral_reward", true, 10, "un menú del lunes gratis", "+34",
            "monday_menu_reward"),
        NOW.minusSeconds(86400));
    return bot;
  }

  private Conversation conversationWithCode(Instant lastInbound, String code) {
    Conversation c = Conversation.start(CONV, BOT_ID, JID, lastInbound);
    c.appendUserMessage(MessageId.of("m_in"), "hola", lastInbound);
    if (code != null) {
      c.assignReferralCode(code, lastInbound);
    }
    return c;
  }

  @Test
  void sendsLinkAndInstructionsWithinWindow() {
    when(conversations.findById(CONV))
        .thenReturn(Optional.of(conversationWithCode(NOW.minusSeconds(3600), "DANILO7K2Q")));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("msg-1");
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsapp.sendText(eq(PHONE_NUMBER_ID), eq(JID), anyString())).thenReturn("wa-out-1");

    Result result = service.send(new Command(OWNER, CONV));

    assertThat(result).isEqualTo(Result.SENT);
    // The message carries the wa.me deep link to the business number with the referrer's code.
    verify(whatsapp).sendText(eq(PHONE_NUMBER_ID), eq(JID), contains("wa.me/34600000091"));
    verify(whatsapp).sendText(eq(PHONE_NUMBER_ID), eq(JID), contains("DANILO7K2Q"));
  }

  @Test
  void changedDeliveryDetailsInvalidateApproval() {
    var bot = bot();
    var customer = conversationWithCode(NOW.minusSeconds(60), "TEA");
    var text = SendReferralKitService.render(bot, bot.whatsappNumber().orElseThrow(), "TEA");
    when(conversations.findById(CONV)).thenReturn(Optional.of(customer));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    for (var cmd : java.util.List.of(
        new Command(OWNER, CONV, BotId.of("other"), PHONE_NUMBER_ID, JID, text),
        new Command(OWNER, CONV, BOT_ID, "old", JID, text),
        new Command(OWNER, CONV, BOT_ID, PHONE_NUMBER_ID, WhatsappJid.of("34555@s.whatsapp.net"), text),
        new Command(OWNER, CONV, BOT_ID, PHONE_NUMBER_ID, JID, "old"))) {
      org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.send(cmd))
          .isInstanceOf(IllegalStateException.class);
    }
    verify(conversations, never()).save(any());
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());
  }

  @Test
  void refusesWhenNoCode() {
    when(conversations.findById(CONV))
        .thenReturn(Optional.of(conversationWithCode(NOW.minusSeconds(3600), null)));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    Result result = service.send(new Command(OWNER, CONV));

    assertThat(result).isEqualTo(Result.NO_CODE);
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());
  }

  @Test
  void refusesOutsideServiceWindow() {
    when(conversations.findById(CONV))
        .thenReturn(Optional.of(conversationWithCode(NOW.minusSeconds(90000), "DANILO7K2Q")));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(clock.now()).thenReturn(NOW);

    Result result = service.send(new Command(OWNER, CONV));

    assertThat(result).isEqualTo(Result.OUTSIDE_WINDOW);
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());
  }
}
