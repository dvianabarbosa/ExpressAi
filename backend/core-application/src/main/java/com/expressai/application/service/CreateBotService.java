package com.expressai.application.service;

import com.expressai.application.service.support.ManagerNumber;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.application.plan.PlanResolver;
import com.expressai.application.port.in.AnnounceChannelUseCase;
import com.expressai.application.port.in.CreateBotUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.PlanLimitExceededException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class CreateBotService implements CreateBotUseCase {

  private final ManagerNumber manager;
  private final ManagerLinks links;
  private final BotRepository bots;
  private final IntegrationRepository integrations;
  private final IdGenerator ids;
  private final Clock clock;
  private final PlanResolver plans;
  private final ProductFlavorPolicy productFlavor;
  private final AnnounceChannelUseCase announceChannel;

  public CreateBotService(
      BotRepository bots,
      IntegrationRepository integrations,
      IdGenerator ids,
      Clock clock,
      PlanResolver plans,
      ProductFlavorPolicy productFlavor,
      AnnounceChannelUseCase announceChannel, ManagerNumber manager, ManagerLinks links) {
    this.links = links;
    this.manager = manager;
    this.bots = Objects.requireNonNull(bots, "bots");
    this.integrations = Objects.requireNonNull(integrations, "integrations");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.plans = Objects.requireNonNull(plans, "plans");
    this.productFlavor = Objects.requireNonNull(productFlavor, "productFlavor");
    this.announceChannel = Objects.requireNonNull(announceChannel, "announceChannel");
  }

  @Override
  public Bot create(Command command) {
    manager.requireAssistantNumber(command.whatsappPhoneNumberId(), null);
    Instant now = clock.now();
    BotId botId = BotId.of(ids.newId());
    Bot bot =
        Bot.create(
            botId,
            command.ownerId(),
            command.name(),
            productFlavor.creationPersonality(command.personality(), command.name()),
            now);
    productFlavor.applyCreationDefaults(bot, now);
    requireAdministrator(command.ownerId());
    enforceBotLimit(command.ownerId());

    String avatar = command.avatarUrl();
    if (avatar != null && !avatar.isBlank()) {
      bot.changeAvatar(avatar, now);
    }

    bot.attachWhatsappPhoneNumber(
        command.whatsappPhoneNumberId(), command.displayPhoneNumber(), now);
    Bot saved = bots.save(bot);

    createIntegrationPlaceholders(botId);
    manager.request(command.ownerId(), bots);
    if (saved.isWhatsappConnected()) {
      announceChannel.announce(saved, ConversationChannel.WHATSAPP);
    }
    return saved;
  }

  @Override
  public Bot createDraft(DraftCommand command) {
    Instant now = clock.now();
    BotId botId = BotId.of(ids.newId());
    Bot bot =
        Bot.create(
            botId,
            command.ownerId(),
            command.name(),
            productFlavor.creationPersonality(command.personality(), command.name()),
            now);
    productFlavor.applyCreationDefaults(bot, now);

    requireAdministrator(command.ownerId());
    if (command.profile() != null) bot.setBusinessProfile(command.profile(), now);
    if (command.language() != null) bot.setLanguage(command.language(), now);
    if (command.avatarPet() != null) {
      bot.choosePet(command.avatarPet(), command.avatarUrl(), now);
    } else if (command.avatarUrl() != null && !command.avatarUrl().isBlank()) {
      bot.changeAvatar(command.avatarUrl(), now);
    }

    // No WhatsApp number yet: the bot stays in CREATED until Coexistence onboarding attaches one.
    Bot saved = bots.saveDraft(bot, () -> enforceBotLimit(command.ownerId()));

    createIntegrationPlaceholders(botId);
    manager.request(command.ownerId(), bots);
    return saved;
  }

  /** The HR product has no administrator step on its first screen. */
  private void requireAdministrator(UserId owner) {
    if (!productFlavor.botIdentityLocked() && manager.needsLink(owner, bots, links)) {
      // Ask for the number now: the refused owner is about to need it.
      manager.request(owner, bots);
      throw new AssistantConflictException("manager_link_required",
          "Link the admin assistant to your WhatsApp first.");
    }
  }

  /** Caps the number of bots an account may own at its effective plan's {@code maxBots}
   *  ({@link PlanResolver}: the paid subscription's plan, else the instance default). Runs after
   *  name/personality validation so malformed requests still fail fast without touching the
   *  repository. */
  private void enforceBotLimit(UserId owner) {
    Plan plan = plans.effectivePlan(owner);
    if (plan.unlimitedBots()) {
      return;
    }
    int current = bots.findByOwner(owner).size();
    if (current >= plan.maxBots()) {
      throw new PlanLimitExceededException(owner, plan, current, plan.maxBots());
    }
  }

  private void createIntegrationPlaceholders(BotId botId) {
    integrations.save(
        Integration.placeholder(
            IntegrationId.of(ids.newId()), botId, IntegrationType.GOOGLE_CALENDAR));
    integrations.save(
        Integration.placeholder(IntegrationId.of(ids.newId()), botId, IntegrationType.GMAIL));
  }
}
