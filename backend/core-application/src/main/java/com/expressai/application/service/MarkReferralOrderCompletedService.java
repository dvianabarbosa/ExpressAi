package com.expressai.application.service;

import com.expressai.application.i18n.BotMessages;
import com.expressai.application.port.in.MarkReferralOrderCompletedUseCase;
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
import com.expressai.domain.id.ReferralDiscountId;
import com.expressai.domain.valuetype.ReferralCampaignSettings;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Implements the referral close-the-loop step. See {@link MarkReferralOrderCompletedUseCase}.
 * Reward percentage, monthly cap and template all come from the bot's
 * {@link ReferralCampaignSettings}; the referrer's reward is the same kind of entitlement the
 * referee got (their own percentage discount), so the programme reuses one {@link ReferralDiscount}
 * table for both sides.
 */
@Service
public final class MarkReferralOrderCompletedService implements MarkReferralOrderCompletedUseCase {

  private final ReferralRepository referrals;
  private final ReferralDiscountRepository discounts;
  private final ConversationRepository conversations;
  private final BotRepository bots;
  private final WhatsappGateway whatsapp;
  private final IdGenerator ids;

  public MarkReferralOrderCompletedService(
      ReferralRepository referrals,
      ReferralDiscountRepository discounts,
      ConversationRepository conversations,
      BotRepository bots,
      WhatsappGateway whatsapp,
      IdGenerator ids) {
    this.referrals = Objects.requireNonNull(referrals, "referrals");
    this.discounts = Objects.requireNonNull(discounts, "discounts");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.whatsapp = Objects.requireNonNull(whatsapp, "whatsapp");
    this.ids = Objects.requireNonNull(ids, "ids");
  }

  @Override
  public void onOrderCompleted(BotId botId, ConversationId refereeConversationId, Instant now) {
    Objects.requireNonNull(botId, "botId");
    Objects.requireNonNull(refereeConversationId, "refereeConversationId");
    Objects.requireNonNull(now, "now");

    // 1) Record that the referee's first-order discount was used — regardless of payment method,
    //    and independent of whether the campaign is still on (bookkeeping for a discount they held).
    discounts
        .findPendingByConversationId(refereeConversationId)
        .ifPresent(
            discount -> {
              discount.markApplied(now);
              discounts.save(discount);
            });

    Optional<Bot> botOpt = bots.findById(botId);
    if (botOpt.isEmpty()) {
      return;
    }
    Bot bot = botOpt.get();
    ReferralCampaignSettings settings = bot.referralCampaign();
    if (!settings.enabled()) {
      return; // campaign off — no referrer reward
    }

    // 2) Complete the referral (idempotent — a retry that already completed it returns here).
    Optional<Referral> referralOpt =
        referrals.findPendingFirstOrderByRefereeConversationId(refereeConversationId);
    if (referralOpt.isEmpty()) {
      return;
    }
    Referral referral = referralOpt.get();
    referral.complete(now);
    referrals.save(referral);

    // Anti-farming cap: at most rewardCapPerMonth rewards per referrer per rolling 30 days. The
    // referral still completes and the referee keeps their discount — we only withhold the extra
    // reward. A non-positive cap means unlimited.
    int cap = settings.referrerRewardCapPerMonth();
    if (cap > 0) {
      int rewardsLast30Days =
          discounts.countByConversationIdAndReasonSince(
              referral.referrerConversationId(),
              ReferralDiscount.Reason.REFERRER_REWARD,
              now.minus(Duration.ofDays(30)));
      if (rewardsLast30Days >= cap) {
        return;
      }
    }

    // 3) Mint the referrer's own reward discount.
    String rewardCode = "GRACIAS-" + ids.newId().substring(0, 5).toUpperCase(Locale.ROOT);
    ReferralDiscount reward = ReferralDiscount.pending(
        ReferralDiscountId.of(ids.newId()),
        botId,
        referral.referrerConversationId(),
        settings.referrerRewardPercent(),
        ReferralDiscount.Reason.REFERRER_REWARD,
        rewardCode,
        now);
    discounts.save(reward);

    // 4) Notify the referrer (Cliente A) proactively.
    notifyReferrer(bot, settings, referral.referrerConversationId(), reward, now);
  }

  /** Free text inside WhatsApp's 24h window; an approved template outside it. Best-effort. The
   *  reward is marked customer-notified only when a send was actually accepted — a reward whose
   *  notice never went out (template in re-review, send failure) stays un-notified, which makes
   *  the bot announce the discount the next time the referrer writes. */
  private void notifyReferrer(
      Bot bot,
      ReferralCampaignSettings settings,
      ConversationId referrerConversationId,
      ReferralDiscount reward,
      Instant now) {
    Optional<Conversation> convOpt = conversations.findById(referrerConversationId);
    Optional<String> phoneNumberId = bot.whatsappPhoneNumberId();
    if (convOpt.isEmpty() || phoneNumberId.isEmpty()) {
      return;
    }
    Conversation referrer = convOpt.get();

    if (referrer.withinServiceWindow(now)) {
      String text = BotMessages.referralRewardNotice(
          bot.language(), reward.code(), settings.referrerRewardPercent(),
          bot.batchPrepayEnabled());
      referrer.appendAssistantMessage(MessageId.of(ids.newId()), text, now);
      conversations.save(referrer);
      whatsapp.sendText(phoneNumberId.get(), referrer.jid(), text);
      reward.markCustomerNotified(now);
      discounts.save(reward);
    } else if (settings.referrerRewardTemplate() != null) {
      String wamid = whatsapp.sendTemplate(
          phoneNumberId.get(),
          referrer.jid(),
          new TemplateMessage(
              settings.referrerRewardTemplate(),
              "en".equals(bot.language()) ? "en" : "es",
              List.of(),
              List.of(reward.code())));
      if (wamid != null) {
        reward.markCustomerNotified(now);
        discounts.save(reward);
      }
    }
  }
}
