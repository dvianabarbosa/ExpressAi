package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.MondayMenuVoucherRepository;
import com.expressai.application.port.out.ReferralRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Referral;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class QualifyReferralReminderServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-06T12:00:00Z");
  private static final String PHONE_NUMBER_ID = "PNID_1";
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final UserId OWNER = UserId.of("u-1");
  private static final ConversationId REFEREE = ConversationId.of("c_b");
  private static final ConversationId REFERRER = ConversationId.of("c_a");
  private static final WhatsappJid REFERRER_JID = WhatsappJid.of("34600000001@s.whatsapp.net");
  private static final WhatsappJid SPANISH_REFEREE = WhatsappJid.of("34600000002@s.whatsapp.net");
  private static final WhatsappJid FOREIGN_REFEREE = WhatsappJid.of("5511999999999@s.whatsapp.net");

  @Mock private ReferralRepository referrals;
  @Mock private MondayMenuVoucherRepository vouchers;
  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private WhatsappGateway whatsapp;
  @Mock private IdGenerator ids;

  private QualifyReferralReminderService service;

  @BeforeEach
  void setUp() {
    service = new QualifyReferralReminderService(
        referrals, vouchers, conversations, bots, whatsapp, ids);
  }

  /** Bot with the campaign + reminder milestone enabled; {@code size} is the milestone size and
   *  {@code prefix} the required phone prefix (null = any). */
  private Bot bot(int size, String prefix) {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "Friendly", NOW.minusSeconds(86400));
    bot.attachWhatsappPhoneNumber(PHONE_NUMBER_ID, "+34600000000", NOW.minusSeconds(86400));
    bot.setCapabilities(java.util.List.of(Bot.CAPABILITY_REFERRAL), NOW.minusSeconds(86400));
    bot.configureReferralCampaign(
        new ReferralCampaignSettings(
            true, 10, 10, 10, 25, "referral_reward", true, size, "un menú del lunes gratis",
            prefix, "monday_menu_reward"),
        NOW.minusSeconds(86400));
    return bot;
  }

  private Referral pendingReferral() {
    return Referral.create(ReferralId.of("ref_1"), BOT_ID, REFERRER, REFEREE, "MARTA742", NOW);
  }

  private Conversation referee(WhatsappJid jid) {
    return Conversation.start(REFEREE, BOT_ID, jid, NOW);
  }

  @Test
  void noOpWhenNotReferred() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(2, "+34")));
    when(referrals.findByRefereeConversationId(REFEREE)).thenReturn(Optional.empty());

    service.onReminderActivated(BOT_ID, REFEREE, NOW);

    verify(referrals, never()).save(any());
    verifyNoInteractions(vouchers, whatsapp);
  }

  @Test
  void milestoneTierDisabledIsNoOp() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "Friendly", NOW.minusSeconds(86400));
    bot.attachWhatsappPhoneNumber(PHONE_NUMBER_ID, "+34600000000", NOW.minusSeconds(86400));
    bot.setCapabilities(java.util.List.of(Bot.CAPABILITY_REFERRAL), NOW.minusSeconds(86400));
    bot.configureReferralCampaign(
        new ReferralCampaignSettings(
            true, 10, 10, 10, 25, "referral_reward", false, 10, null, "+34", null),
        NOW.minusSeconds(86400));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    service.onReminderActivated(BOT_ID, REFEREE, NOW);

    verify(referrals, never()).save(any());
    verifyNoInteractions(vouchers, whatsapp);
  }

  @Test
  void doesNotCountRefereeFailingPhonePrefix() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(2, "+34")));
    when(referrals.findByRefereeConversationId(REFEREE)).thenReturn(Optional.of(pendingReferral()));
    when(conversations.findById(REFEREE)).thenReturn(Optional.of(referee(FOREIGN_REFEREE)));

    service.onReminderActivated(BOT_ID, REFEREE, NOW);

    verify(referrals, never()).save(any());
    verifyNoInteractions(vouchers, whatsapp);
  }

  @Test
  void qualifiesRefereeButNoVoucherBelowMilestone() {
    Referral referral = pendingReferral();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(2, "+34")));
    when(referrals.findByRefereeConversationId(REFEREE)).thenReturn(Optional.of(referral));
    when(conversations.findById(REFEREE)).thenReturn(Optional.of(referee(SPANISH_REFEREE)));
    when(referrals.countReminderQualifiedByReferrer(REFERRER)).thenReturn(1); // below size 2

    service.onReminderActivated(BOT_ID, REFEREE, NOW);

    assertThat(referral.isReminderQualified()).isTrue();
    verify(referrals).save(referral);
    verifyNoInteractions(vouchers, whatsapp);
  }

  @Test
  void grantsVoucherAndNotifiesAtMilestone() {
    Referral referral = pendingReferral();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(2, "+34")));
    when(referrals.findByRefereeConversationId(REFEREE)).thenReturn(Optional.of(referral));
    when(conversations.findById(REFEREE)).thenReturn(Optional.of(referee(SPANISH_REFEREE)));
    when(referrals.countReminderQualifiedByReferrer(REFERRER)).thenReturn(2); // hits size 2
    when(ids.newId()).thenReturn("abcde12345");
    Conversation referrer = Conversation.start(REFERRER, BOT_ID, REFERRER_JID, NOW.minusSeconds(3600));
    referrer.appendUserMessage(MessageId.of("m_in"), "hola", NOW.minusSeconds(3600));
    when(conversations.findById(REFERRER)).thenReturn(Optional.of(referrer));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    service.onReminderActivated(BOT_ID, REFEREE, NOW);

    verify(vouchers).save(any());
    verify(whatsapp).sendText(eq(PHONE_NUMBER_ID), eq(REFERRER_JID), anyString());
  }

  @Test
  void countsAnyNumberWhenNoPrefixRequired() {
    Referral referral = pendingReferral();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(2, null))); // no prefix requirement
    when(referrals.findByRefereeConversationId(REFEREE)).thenReturn(Optional.of(referral));
    when(conversations.findById(REFEREE)).thenReturn(Optional.of(referee(FOREIGN_REFEREE)));
    when(referrals.countReminderQualifiedByReferrer(REFERRER)).thenReturn(1);

    service.onReminderActivated(BOT_ID, REFEREE, NOW);

    // A foreign number now qualifies because no prefix is required.
    assertThat(referral.isReminderQualified()).isTrue();
    verify(referrals).save(referral);
  }

  @Test
  void doesNotDoubleCountAlreadyQualifiedReferral() {
    Referral referral = pendingReferral();
    referral.markReminderQualified(NOW.minusSeconds(60));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(2, "+34")));
    when(referrals.findByRefereeConversationId(REFEREE)).thenReturn(Optional.of(referral));

    service.onReminderActivated(BOT_ID, REFEREE, NOW);

    verify(referrals, never()).save(any());
    verifyNoInteractions(vouchers, whatsapp);
  }
}
