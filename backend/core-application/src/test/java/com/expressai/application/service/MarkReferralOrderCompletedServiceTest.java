package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ReferralDiscountRepository;
import com.expressai.application.port.out.ReferralRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Referral;
import com.expressai.domain.entity.ReferralDiscount;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.ReferralId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.ReferralCampaignSettings;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MarkReferralOrderCompletedServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-06T12:00:00Z");
  private static final String PHONE_NUMBER_ID = "PNID_1";
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final UserId OWNER = UserId.of("u-1");
  private static final ConversationId REFEREE = ConversationId.of("c_b");
  private static final ConversationId REFERRER = ConversationId.of("c_a");
  private static final WhatsappJid REFERRER_JID = WhatsappJid.of("34600000001@s.whatsapp.net");

  @Mock private ReferralRepository referrals;
  @Mock private ReferralDiscountRepository discounts;
  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private WhatsappGateway whatsapp;
  @Mock private IdGenerator ids;

  private MarkReferralOrderCompletedService service;

  @BeforeEach
  void setUp() {
    service = new MarkReferralOrderCompletedService(
        referrals, discounts, conversations, bots, whatsapp, ids);
  }

  /** Bot with the referral campaign enabled; {@code cap} is the per-referrer reward cap. */
  private Bot bot(int cap) {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "Friendly", NOW.minusSeconds(86400));
    bot.attachWhatsappPhoneNumber(PHONE_NUMBER_ID, "+34600000000", NOW.minusSeconds(86400));
    bot.setCapabilities(java.util.List.of(Bot.CAPABILITY_REFERRAL), NOW.minusSeconds(86400));
    bot.configureReferralCampaign(
        new ReferralCampaignSettings(
            true, 10, 10, cap, 25, "referral_reward", true, 10, "un menú del lunes gratis", "+34",
            "monday_menu_reward"),
        NOW.minusSeconds(86400));
    return bot;
  }

  private Referral referral() {
    return Referral.create(ReferralId.of("ref_1"), BOT_ID, REFERRER, REFEREE, "MARTA742", NOW.minusSeconds(7200));
  }

  private Conversation referrer(Instant lastInbound) {
    Conversation c = Conversation.start(REFERRER, BOT_ID, REFERRER_JID, lastInbound);
    c.appendUserMessage(MessageId.of("m_in"), "hola", lastInbound);
    return c;
  }

  @Test
  void noPendingReferralIsANoOp() {
    when(discounts.findPendingByConversationId(REFEREE)).thenReturn(Optional.empty());
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(10)));
    when(referrals.findPendingFirstOrderByRefereeConversationId(REFEREE))
        .thenReturn(Optional.empty());

    service.onOrderCompleted(BOT_ID, REFEREE, NOW);

    verify(referrals, never()).save(any());
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());
    verify(whatsapp, never()).sendTemplate(anyString(), any(), any());
  }

  @Test
  void completesReferralAppliesDiscountMintsRewardAndNotifiesWithinWindow() {
    ReferralDiscount refereeDiscount =
        ReferralDiscount.pending(
            com.expressai.domain.id.ReferralDiscountId.of("rd_b"),
            BOT_ID, REFEREE, 10, ReferralDiscount.Reason.REFERRED_SIGNUP, "MARTA742",
            NOW.minusSeconds(7200));
    Referral referral = referral();
    when(discounts.findPendingByConversationId(REFEREE)).thenReturn(Optional.of(refereeDiscount));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(10)));
    when(referrals.findPendingFirstOrderByRefereeConversationId(REFEREE))
        .thenReturn(Optional.of(referral));
    when(ids.newId()).thenReturn("abcde12345");
    when(conversations.findById(REFERRER)).thenReturn(Optional.of(referrer(NOW.minusSeconds(3600))));

    service.onOrderCompleted(BOT_ID, REFEREE, NOW);

    assertThat(refereeDiscount.status()).isEqualTo(ReferralDiscount.Status.APPLIED);
    verify(discounts).save(refereeDiscount);
    assertThat(referral.status()).isEqualTo(Referral.Status.COMPLETED);
    verify(referrals).save(referral);

    ArgumentCaptor<ReferralDiscount> rewardCaptor = ArgumentCaptor.forClass(ReferralDiscount.class);
    verify(discounts, org.mockito.Mockito.atLeastOnce()).save(rewardCaptor.capture());
    ReferralDiscount reward =
        rewardCaptor.getAllValues().stream()
            .filter(d -> d.reason() == ReferralDiscount.Reason.REFERRER_REWARD)
            .findFirst()
            .orElseThrow();
    assertThat(reward.conversationId()).isEqualTo(REFERRER);
    assertThat(reward.percentOff()).isEqualTo(10);
    assertThat(reward.code()).startsWith("GRACIAS-");
    // The in-window free text told them — no announcement needed on their next message.
    assertThat(reward.customerNotifiedAt()).isPresent();

    verify(whatsapp).sendText(eq(PHONE_NUMBER_ID), eq(REFERRER_JID), anyString());
    verify(whatsapp, never()).sendTemplate(anyString(), any(), any());
  }

  @Test
  void doesNotRewardReferrerBeyondMonthlyCap() {
    Referral referral = referral();
    when(discounts.findPendingByConversationId(REFEREE)).thenReturn(Optional.empty());
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(2)));
    when(referrals.findPendingFirstOrderByRefereeConversationId(REFEREE))
        .thenReturn(Optional.of(referral));
    when(discounts.countByConversationIdAndReasonSince(
            eq(REFERRER), eq(ReferralDiscount.Reason.REFERRER_REWARD), any()))
        .thenReturn(2);

    service.onOrderCompleted(BOT_ID, REFEREE, NOW);

    assertThat(referral.status()).isEqualTo(Referral.Status.COMPLETED);
    verify(referrals).save(referral);
    verify(discounts, never()).save(any());
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());
    verify(whatsapp, never()).sendTemplate(anyString(), any(), any());
  }

  @Test
  void notifiesViaTemplateOutsideWindow() {
    Referral referral = referral();
    when(discounts.findPendingByConversationId(REFEREE)).thenReturn(Optional.empty());
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(10)));
    when(referrals.findPendingFirstOrderByRefereeConversationId(REFEREE))
        .thenReturn(Optional.of(referral));
    when(ids.newId()).thenReturn("abcde12345");
    // Referrer last messaged 25h ago → outside the 24h window.
    when(conversations.findById(REFERRER)).thenReturn(Optional.of(referrer(NOW.minusSeconds(90000))));

    service.onOrderCompleted(BOT_ID, REFEREE, NOW);

    ArgumentCaptor<TemplateMessage> tpl = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq(PHONE_NUMBER_ID), eq(REFERRER_JID), tpl.capture());
    assertThat(tpl.getValue().name()).isEqualTo("referral_reward");
    assertThat(tpl.getValue().bodyParams()).hasSize(1);
    assertThat(tpl.getValue().bodyParams().get(0)).startsWith("GRACIAS-");
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());

    // The template send was NOT accepted (mock returns null wamid) — the reward stays
    // un-notified so the bot announces it the next time the referrer writes.
    ArgumentCaptor<ReferralDiscount> saved = ArgumentCaptor.forClass(ReferralDiscount.class);
    verify(discounts).save(saved.capture());
    assertThat(saved.getValue().customerNotifiedAt()).isEmpty();
  }

  @Test
  void acceptedTemplateSendCountsAsNotified() {
    Referral referral = referral();
    when(discounts.findPendingByConversationId(REFEREE)).thenReturn(Optional.empty());
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(10)));
    when(referrals.findPendingFirstOrderByRefereeConversationId(REFEREE))
        .thenReturn(Optional.of(referral));
    when(ids.newId()).thenReturn("abcde12345");
    when(conversations.findById(REFERRER)).thenReturn(Optional.of(referrer(NOW.minusSeconds(90000))));
    when(whatsapp.sendTemplate(anyString(), any(), any())).thenReturn("wamid_tpl");

    service.onOrderCompleted(BOT_ID, REFEREE, NOW);

    ArgumentCaptor<ReferralDiscount> saved = ArgumentCaptor.forClass(ReferralDiscount.class);
    verify(discounts, org.mockito.Mockito.atLeastOnce()).save(saved.capture());
    assertThat(saved.getValue().customerNotifiedAt()).isPresent();
  }
}
