package com.expressai.application.service;

import com.expressai.application.i18n.BotMessages;
import com.expressai.application.port.in.SendReferralKitUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.id.MessageId;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class SendReferralKitService implements SendReferralKitUseCase {

  private final ConversationRepository conversations;
  private final BotRepository bots;
  private final WhatsappGateway whatsapp;
  private final IdGenerator ids;
  private final Clock clock;

  public SendReferralKitService(
      ConversationRepository conversations,
      BotRepository bots,
      WhatsappGateway whatsapp,
      IdGenerator ids,
      Clock clock) {
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.whatsapp = Objects.requireNonNull(whatsapp, "whatsapp");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Result send(Command command) {
    Conversation conversation = conversations.findById(command.conversationId())
        .orElseThrow(() -> new ConversationNotFoundException(command.conversationId()));
    Bot bot = bots.findById(conversation.botId())
        .orElseThrow(() -> new BotNotFoundException(conversation.botId()));
    bot.assertOwnedBy(command.requesterId());

    com.expressai.domain.valuetype.ReferralCampaignSettings settings = bot.referralCampaign();
    if (!settings.enabled()) {
      return Result.CAMPAIGN_DISABLED;
    }
    String code = conversation.referralCode().orElse(null);
    if (code == null) {
      return Result.NO_CODE;
    }
    String businessNumber = bot.whatsappNumber().orElse(null);
    if (businessNumber == null || businessNumber.isBlank()) {
      return Result.NO_WHATSAPP_NUMBER;
    }
    Instant now = clock.now();
    // Free-form text is only allowed inside the 24h window; otherwise the Cloud API rejects it.
    if (!conversation.withinServiceWindow(now)) {
      return Result.OUTSIDE_WINDOW;
    }

    String text = render(bot, businessNumber, code);
    if (command.expectedBot() != null && (!command.expectedBot().equals(bot.id())
        || !command.expectedBot().equals(conversation.botId()) || !command.conversationId().equals(conversation.id())
        || !conversation.jid().equals(command.expectedRecipient())
        || !bot.whatsappPhoneNumberId().orElseThrow().equals(command.expectedSender())
        || !text.equals(command.expectedText()) || conversation.isOwnerAdmin()
        || conversation.isHidden() || conversation.isMarketingOptedOut() || conversation.isBotPaused()
        || conversation.channel() != com.expressai.domain.enums.ConversationChannel.WHATSAPP)) {
      throw new IllegalStateException();
    }
    Message msg = conversation.appendAssistantMessage(MessageId.of(ids.newId()), text, now);
    conversations.save(conversation);

    String sentId = whatsapp.sendText(
        bot.whatsappPhoneNumberId().orElseThrow(), conversation.jid(), text);
    if (command.expectedBot() != null && (sentId == null || sentId.isBlank())) {
      throw new IllegalStateException();
    }
    if (sentId != null) {
      conversations.attachWabaMessageId(msg.id(), sentId);
    }
    return Result.SENT;
  }

  /** Click-to-chat deep link to the BUSINESS number, pre-filled with "Vengo invitado por CODE" so
   *  the interceptor recognises the referral. The referrer's own number never appears. */
  static String render(Bot bot, String businessNumber, String code) {
    var settings = bot.referralCampaign();
    String link = buildShareLink(businessNumber, code);
    return BotMessages.referralKit(
        bot.language(), link, code,
        settings.refereeDiscountPercent(),
        settings.referrerRewardPercent(),
        settings.reminderMilestoneEnabled(),
        settings.reminderMilestoneSize(),
        settings.milestoneRewardLabel());
  }

  private static String buildShareLink(String businessNumber, String code) {
    String digits = businessNumber.replaceAll("\\D", "");
    String message = "¡Hola! Quiero mi descuento. Vengo invitado por " + code;
    String encoded = URLEncoder.encode(message, StandardCharsets.UTF_8).replace("+", "%20");
    return "https://wa.me/" + digits + "?text=" + encoded;
  }
}
