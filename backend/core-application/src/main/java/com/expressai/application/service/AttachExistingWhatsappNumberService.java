package com.expressai.application.service;

import com.expressai.application.service.support.ManagerNumber;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.application.port.in.AnnounceChannelUseCase;
import com.expressai.application.port.in.AttachExistingWhatsappNumberUseCase;
import com.expressai.application.port.in.ProvisionVoicemailUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.application.port.out.WabaPhoneNumberDirectory;
import com.expressai.application.port.out.WabaPhoneNumberDirectory.WabaPhoneNumber;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class AttachExistingWhatsappNumberService
    implements AttachExistingWhatsappNumberUseCase {

  private final ManagerNumber manager;
  private final BotRepository bots;
  private final WabaPhoneNumberDirectory directory;
  private final WabaAppSubscriptionGateway subscription;
  private final Clock clock;
  private final ProvisionVoicemailUseCase provisionVoicemail;
  private final AnnounceChannelUseCase announceChannel;

  public AttachExistingWhatsappNumberService(
      BotRepository bots,
      WabaPhoneNumberDirectory directory,
      WabaAppSubscriptionGateway subscription,
      Clock clock,
      ProvisionVoicemailUseCase provisionVoicemail,
      AnnounceChannelUseCase announceChannel, ManagerNumber manager) {
    this.manager = manager;
    this.bots = Objects.requireNonNull(bots, "bots");
    this.directory = Objects.requireNonNull(directory, "directory");
    this.subscription = Objects.requireNonNull(subscription, "subscription");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.provisionVoicemail = Objects.requireNonNull(provisionVoicemail, "provisionVoicemail");
    this.announceChannel = Objects.requireNonNull(announceChannel, "announceChannel");
  }

  @Override
  public Bot attach(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.ownerId());
    manager.requireAssistantNumber(command.phoneNumberId(), bot.id());

    if (bot.whatsappPhoneNumberId().filter(command.phoneNumberId()::equals).isPresent()) {
      return bot;
    }
    if (bot.whatsappPhoneNumberId().isPresent()) {
      throw new IllegalStateException(
          "This bot already has a WhatsApp number. Disconnect it before attaching another.");
    }
    bots.findByWhatsappPhoneNumberId(command.phoneNumberId()).ifPresent(existing -> {
      throw new IllegalStateException(
          "WhatsApp number is already connected to another bot: " + existing.id().value());
    });

    // Meta first, before anything is saved: a wrong id, or a WABA that is no longer shared with
    // our token, must be refused here rather than stored as a CONNECTED bot that never answers.
    WabaPhoneNumber number = directory.listPhoneNumbers(command.wabaId()).stream()
        .filter(n -> command.phoneNumberId().equals(n.id()))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException(
            "Phone number id " + command.phoneNumberId() + " is not on WhatsApp Business Account "
                + command.wabaId() + "."));

    subscription.subscribeApp(command.wabaId());

    Instant now = clock.now();
    bot.setWhatsappBusinessAccountId(command.wabaId(), now);
    bot.attachWhatsappPhoneNumber(number.id(), digitsOf(number.displayPhoneNumber()), now);
    bot.setCoexistence(number.onBusinessApp(), now);
    Bot saved = bots.save(bot);
    if (saved.voicemail().isPending()) {
      provisionVoicemail.submit(saved.id());
    }
    announceChannel.announce(saved, ConversationChannel.WHATSAPP);
    return saved;
  }

  /** Meta displays "+34 600 00 00 99"; bots store the bare digits the webhooks carry. */
  private static String digitsOf(String display) {
    if (display == null) {
      return null;
    }
    String digits = display.replaceAll("\\D", "");
    return digits.isEmpty() ? null : digits;
  }
}
