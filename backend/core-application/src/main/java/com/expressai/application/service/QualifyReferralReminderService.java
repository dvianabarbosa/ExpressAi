package com.expressai.application.service;

import com.expressai.application.i18n.BotMessages;
import com.expressai.application.port.in.QualifyReferralReminderUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.MondayMenuVoucherRepository;
import com.expressai.application.port.out.ReferralRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.MondayMenuVoucher;
import com.expressai.domain.entity.Referral;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.MondayMenuVoucherId;
import com.expressai.domain.valuetype.ReferralCampaignSettings;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Implements the reminder-milestone referral campaign. See {@link QualifyReferralReminderUseCase}.
 *  All knobs (whether the tier is on, the milestone size, the required phone prefix, the reward
 *  label and template) come from the bot's {@link ReferralCampaignSettings}. */
@Service
public final class QualifyReferralReminderService implements QualifyReferralReminderUseCase {

  private final ReferralRepository referrals;
  private final MondayMenuVoucherRepository vouchers;
  private final ConversationRepository conversations;
  private final BotRepository bots;
  private final WhatsappGateway whatsapp;
  private final IdGenerator ids;

  public QualifyReferralReminderService(
      ReferralRepository referrals,
      MondayMenuVoucherRepository vouchers,
      ConversationRepository conversations,
      BotRepository bots,
      WhatsappGateway whatsapp,
      IdGenerator ids) {
    this.referrals = Objects.requireNonNull(referrals, "referrals");
    this.vouchers = Objects.requireNonNull(vouchers, "vouchers");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.whatsapp = Objects.requireNonNull(whatsapp, "whatsapp");
    this.ids = Objects.requireNonNull(ids, "ids");
  }

  @Override
  public void onReminderActivated(BotId botId, ConversationId refereeConversationId, Instant now) {
    Objects.requireNonNull(botId, "botId");
    Objects.requireNonNull(refereeConversationId, "refereeConversationId");
    Objects.requireNonNull(now, "now");

    Optional<Bot> botOpt = bots.findById(botId);
    if (botOpt.isEmpty()) {
      return;
    }
    Bot bot = botOpt.get();
    ReferralCampaignSettings settings = bot.referralCampaign();
    if (!settings.enabled() || !settings.reminderMilestoneEnabled()) {
      return; // campaign or milestone tier off for this bot
    }

    Optional<Referral> referralOpt = referrals.findByRefereeConversationId(refereeConversationId);
    if (referralOpt.isEmpty()) {
      return; // not a referred customer
    }
    Referral referral = referralOpt.get();
    if (referral.isReminderQualified()) {
      return; // already counted — sticky, never double-counts
    }

    // Phone-prefix requirement (e.g. "+34"): only matching referees count. Null = any number.
    Optional<Conversation> referee = conversations.findById(refereeConversationId);
    if (referee.isEmpty()
        || !matchesPrefix(referee.get(), settings.milestoneRequiredPhonePrefix())) {
      return;
    }

    if (!referral.markReminderQualified(now)) {
      return;
    }
    referrals.save(referral);

    int milestoneSize = settings.reminderMilestoneSize();
    int qualified = referrals.countReminderQualifiedByReferrer(referral.referrerConversationId());
    if (qualified > 0 && qualified % milestoneSize == 0) {
      grantReward(bot, settings, referral.referrerConversationId(), qualified, now);
    }
  }

  private static boolean matchesPrefix(Conversation conversation, String requiredPrefix) {
    if (requiredPrefix == null) {
      return true; // no country restriction
    }
    try {
      return conversation.jid().toE164().value().startsWith(requiredPrefix);
    } catch (RuntimeException ex) {
      return false; // non-individual JID or unparseable number
    }
  }

  private void grantReward(
      Bot bot,
      ReferralCampaignSettings settings,
      ConversationId referrerConversationId,
      int milestone,
      Instant now) {
    String code = "PREMIO-" + ids.newId().substring(0, 5).toUpperCase(Locale.ROOT);
    vouchers.save(
        MondayMenuVoucher.grant(
            MondayMenuVoucherId.of(ids.newId()), bot.id(), referrerConversationId, code,
            milestone, now));
    notifyReferrer(bot, settings, referrerConversationId, code, now);
  }

  /** Free text inside WhatsApp's 24h window; an approved template outside it. Best-effort. */
  private void notifyReferrer(
      Bot bot,
      ReferralCampaignSettings settings,
      ConversationId referrerConversationId,
      String code,
      Instant now) {
    Optional<Conversation> convOpt = conversations.findById(referrerConversationId);
    Optional<String> phoneNumberId = bot.whatsappPhoneNumberId();
    if (convOpt.isEmpty() || phoneNumberId.isEmpty()) {
      return;
    }
    Conversation referrer = convOpt.get();

    if (referrer.withinServiceWindow(now)) {
      String text = BotMessages.mondayMenuRewardNotice(
          bot.language(), code, settings.reminderMilestoneSize(), settings.milestoneRewardLabel());
      referrer.appendAssistantMessage(MessageId.of(ids.newId()), text, now);
      conversations.save(referrer);
      whatsapp.sendText(phoneNumberId.get(), referrer.jid(), text);
    } else if (settings.milestoneRewardTemplate() != null) {
      whatsapp.sendTemplate(
          phoneNumberId.get(),
          referrer.jid(),
          new TemplateMessage(
              settings.milestoneRewardTemplate(),
              "en".equals(bot.language()) ? "en" : "es",
              List.of(),
              List.of(code)));
    }
    // else: outside the window and no template configured — nothing we can send.
  }
}
