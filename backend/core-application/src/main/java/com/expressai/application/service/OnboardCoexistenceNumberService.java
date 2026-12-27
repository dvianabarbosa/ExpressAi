package com.expressai.application.service;

import com.expressai.application.service.support.ManagerNumber;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.application.port.in.AnnounceChannelUseCase;
import com.expressai.application.port.in.OnboardCoexistenceNumberUseCase;
import com.expressai.application.port.in.ProvisionVoicemailUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.MetaEmbeddedSignupClient;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class OnboardCoexistenceNumberService implements OnboardCoexistenceNumberUseCase {

  private final ManagerNumber manager;
  private final BotRepository bots;
  private final MetaEmbeddedSignupClient embeddedSignup;
  private final WabaAppSubscriptionGateway subscription;
  private final Clock clock;
  private final ProvisionVoicemailUseCase provisionVoicemail;
  private final AnnounceChannelUseCase announceChannel;

  public OnboardCoexistenceNumberService(
      BotRepository bots,
      MetaEmbeddedSignupClient embeddedSignup,
      WabaAppSubscriptionGateway subscription,
      Clock clock,
      ProvisionVoicemailUseCase provisionVoicemail,
      AnnounceChannelUseCase announceChannel, ManagerNumber manager) {
    this.manager = manager;
    this.bots = Objects.requireNonNull(bots, "bots");
    this.embeddedSignup = Objects.requireNonNull(embeddedSignup, "embeddedSignup");
    this.subscription = Objects.requireNonNull(subscription, "subscription");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.provisionVoicemail = Objects.requireNonNull(provisionVoicemail, "provisionVoicemail");
    this.announceChannel = Objects.requireNonNull(announceChannel, "announceChannel");
  }

  @Override
  public Bot onboard(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.ownerId());
    manager.requireAssistantNumber(command.phoneNumberId(), bot.id());

    // Idempotency: this number is already attached to THIS bot in coexistence mode → no-op. The
    // embedded-signup code is single-use, so we must not try to exchange it again on a retry.
    if (bot.isCoexistence()
        && bot.whatsappPhoneNumberId().filter(command.phoneNumberId()::equals).isPresent()) {
      return bot;
    }

    // The number must not already be bound to a different bot.
    bots.findByWhatsappPhoneNumberId(command.phoneNumberId()).ifPresent(existing -> {
      if (!existing.id().equals(bot.id())) {
        throw new IllegalStateException(
            "WhatsApp number is already connected to another bot: " + existing.id().value());
      }
    });

    // Complete Meta's handshake: exchange the code, then subscribe our app to the client's WABA so
    // its webhooks reach us and our system-user token can operate on it. The exchanged token is not
    // persisted — ongoing Cloud API calls use the system-user token.
    String businessToken = embeddedSignup.exchangeCodeForToken(command.code());
    if (!embeddedSignup.grants(businessToken, command.wabaId(), command.phoneNumberId())) {
      throw new IllegalArgumentException(
          "Meta did not share that WhatsApp number in this sign-up. Connect it again.");
    }
    subscription.subscribeApp(command.wabaId());

    // Attach the existing number in coexistence mode. No /register call: the number stays live on
    // the WhatsApp Business app and was registered for the Cloud API by the device-link.
    Instant now = clock.now();
    bot.setWhatsappBusinessAccountId(command.wabaId(), now);
    bot.attachWhatsappPhoneNumber(command.phoneNumberId(), null, now); // → status CONNECTED
    bot.setCoexistence(true, now);
    Bot saved = bots.save(bot);
    // Voice calls enabled before the number existed: attaching opened the voicemail request,
    // and submitting here is what makes the stale tick crash recovery rather than the path.
    if (saved.voicemail().isPending()) {
      provisionVoicemail.submit(saved.id());
    }
    announceChannel.announce(saved, ConversationChannel.WHATSAPP);
    return saved;
  }
}
