package com.expressai.persistence.referral;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.MondayMenuVoucherRepository;
import com.expressai.application.port.out.ReferralDiscountRepository;
import com.expressai.application.port.out.ReferralRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.MondayMenuVoucher;
import com.expressai.domain.entity.Referral;
import com.expressai.domain.entity.ReferralDiscount;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MondayMenuVoucherId;
import com.expressai.domain.id.ReferralDiscountId;
import com.expressai.domain.id.ReferralId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.conversation.ConversationRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({
    ReferralRepositoryAdapter.class,
    ReferralDiscountRepositoryAdapter.class,
    MondayMenuVoucherRepositoryAdapter.class,
    ConversationRepositoryAdapter.class,
    BotRepositoryAdapter.class,
    UserRepositoryAdapter.class
})
class ReferralPersistenceIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-06-06T10:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired ReferralRepository referrals;
  @Autowired ReferralDiscountRepository discounts;
  @Autowired MondayMenuVoucherRepository vouchers;
  @Autowired ConversationRepository conversations;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private BotId botId;
  private ConversationId referrer;
  private ConversationId referee;

  @BeforeEach
  void seed() {
    UserId ownerId = UserId.of("u_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    botId = BotId.of("b_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Casa Ejemplo", "friendly", T0));
    referrer = ConversationId.of("ca_" + System.nanoTime());
    referee = ConversationId.of("cb_" + System.nanoTime());
    conversations.save(
        Conversation.start(referrer, botId, WhatsappJid.of("34999000001@s.whatsapp.net"), T0));
    conversations.save(
        Conversation.start(referee, botId, WhatsappJid.of("34999000002@s.whatsapp.net"), T0));
  }

  @Test
  void referralCodeRoundtripsOnConversation() {
    Conversation a = conversations.findById(referrer).orElseThrow();
    a.assignReferralCode("marta742", T0);
    conversations.save(a);

    assertThat(conversations.findByBotIdAndReferralCode(botId, "MARTA742").map(Conversation::id))
        .contains(referrer);
    // Unknown code resolves to empty.
    assertThat(conversations.findByBotIdAndReferralCode(botId, "NOPE000")).isEmpty();
  }

  @Test
  void referralLifecycleRoundtrips() {
    referrals.save(
        Referral.create(ReferralId.of("ref_1"), botId, referrer, referee, "MARTA742", T0));

    assertThat(referrals.findByRefereeConversationId(referee)).isPresent();
    assertThat(referrals.findPendingFirstOrderByRefereeConversationId(referee)).isPresent();

    Referral loaded = referrals.findByRefereeConversationId(referee).orElseThrow();
    loaded.complete(T0.plusSeconds(3600));
    referrals.save(loaded);

    assertThat(referrals.findPendingFirstOrderByRefereeConversationId(referee)).isEmpty();
    Referral completed = referrals.findByRefereeConversationId(referee).orElseThrow();
    assertThat(completed.status()).isEqualTo(Referral.Status.COMPLETED);
    assertThat(completed.completedAt()).isPresent();
  }

  @Test
  void pendingDiscountRoundtripsAndIsConsumedOnApply() {
    discounts.save(
        ReferralDiscount.pending(
            ReferralDiscountId.of("rd_1"),
            botId,
            referee,
            10,
            ReferralDiscount.Reason.REFERRED_SIGNUP,
            "MARTA742",
            T0));

    ReferralDiscount pending = discounts.findPendingByConversationId(referee).orElseThrow();
    assertThat(pending.percentOff()).isEqualTo(10);
    assertThat(pending.customerNotifiedAt()).isEmpty();

    // The customer-notified marker roundtrips (it drives the announce-on-next-message logic).
    pending.markCustomerNotified(T0.plusSeconds(30));
    discounts.save(pending);
    assertThat(discounts.findPendingByConversationId(referee).orElseThrow().customerNotifiedAt())
        .contains(T0.plusSeconds(30));

    pending.markApplied(T0.plusSeconds(60));
    discounts.save(pending);

    // No longer outstanding once applied.
    assertThat(discounts.findPendingByConversationId(referee)).isEmpty();
  }

  @Test
  void reminderQualificationCountsTowardReferrerAndVoucherRoundtrips() {
    Referral referral =
        Referral.create(ReferralId.of("ref_1"), botId, referrer, referee, "MARTA742", T0);
    assertThat(referrals.countReminderQualifiedByReferrer(referrer)).isZero();

    referral.markReminderQualified(T0.plusSeconds(10));
    referrals.save(referral);

    assertThat(referrals.countReminderQualifiedByReferrer(referrer)).isEqualTo(1);
    // Re-loading preserves the sticky qualification.
    assertThat(referrals.findByRefereeConversationId(referee).orElseThrow().isReminderQualified())
        .isTrue();

    vouchers.save(
        MondayMenuVoucher.grant(
            MondayMenuVoucherId.of("v_1"), botId, referrer, "LUNES-GRATIS-ABCDE", 10, T0));
    // Saved without error (the table + FK exist); persistence is the only thing under test here.
  }
}
