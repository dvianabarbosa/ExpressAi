package com.expressai.application.service;

import com.expressai.application.port.in.Patch;
import com.expressai.application.port.in.RefreshWebsiteKnowledgeUseCase;
import com.expressai.application.port.in.UpdateBotSettingsUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstructionVersionRepository;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.application.service.support.InstructionEdits;
import com.expressai.application.service.support.ManagerSettings;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstructionVersion.Source;
import com.expressai.domain.entity.InstructionVersion;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.valuetype.BrandColors;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.PetLook;
import java.lang.System.Logger.Level;
import java.lang.System.Logger;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;

@Service
public final class UpdateBotSettingsService implements UpdateBotSettingsUseCase {

  private static final Logger log =
      System.getLogger(UpdateBotSettingsService.class.getName());

  private static final int MAX_EMAIL_ALLOWLIST = 50;

  private final InstructionVersionRepository versions;
  private final IdGenerator ids;
  private final BotRepository bots;
  private final Clock clock;
  private final ProductFlavorPolicy productFlavor;
  private final RefreshWebsiteKnowledgeUseCase websiteKnowledge;
  private final WabaAppSubscriptionGateway wabaSubscription;

  public UpdateBotSettingsService(
      BotRepository bots, Clock clock, ProductFlavorPolicy productFlavor,
      RefreshWebsiteKnowledgeUseCase websiteKnowledge,
      WabaAppSubscriptionGateway wabaSubscription,
      InstructionVersionRepository versions, IdGenerator ids) {
    this.versions = Objects.requireNonNull(versions);
    this.ids = Objects.requireNonNull(ids);
    this.bots = Objects.requireNonNull(bots, "bots");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.productFlavor = Objects.requireNonNull(productFlavor, "productFlavor");
    this.websiteKnowledge = Objects.requireNonNull(websiteKnowledge, "websiteKnowledge");
    this.wabaSubscription = Objects.requireNonNull(wabaSubscription, "wabaSubscription");
  }

  @Override
  public Bot update(Command command) {
    BotId botId = command.botId();
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(command.requesterId());

    validate(command);
    if (productFlavor.botIdentityLocked() && command.source() != Source.OWNER) {
      throw new AssistantConflictException("instructions_locked", "Instructions are fixed.");
    }
    if (command.expectedBaseHash() != null
        && !InstructionEdits.hash(bot.personality()).equals(command.expectedBaseHash())) {
      throw new AssistantConflictException("instructions_stale", "Instructions have changed.");
    }

    Instant now = clock.now();
    String wabaBefore = bot.whatsappBusinessAccountId().orElse(null);
    apply(command, bot, now);
    boolean changed = false;
    if (!productFlavor.botIdentityLocked()
        && command.personality() instanceof Patch.Set<String>(String next)
        && !bot.personality().equals(next)) {
      if (next == null || next.isBlank()) {
        throw new IllegalArgumentException("personality must not be blank");
      }
      remember(bot, command.source(), now);
      bot.changePersonality(next, now);
      changed = true;
    }

    Bot saved = bots.save(bot);
    if (changed) {
      try {
        versions.trim(botId, InstructionVersionRepository.KEEP);
      } catch (RuntimeException ex) {
        log.log(Level.WARNING, "[settings] history trim failed bot={0} cause={1}",
            botId.value(), ex.getClass().getSimpleName());
      }
    }
    String wabaAfter = saved.whatsappBusinessAccountId().orElse(null);
    if (wabaAfter != null && !wabaAfter.equals(wabaBefore)) {
      subscribeToWaba(wabaAfter, botId);
    }
    // The setter stamps requestedAt = now only when the website itself changed this call, so
    // this is exactly "a fetch was just queued" — not "a fetch is pending from earlier".
    if (saved.websiteKnowledge().isPending() && now.equals(saved.websiteKnowledge().requestedAt())) {
      websiteKnowledge.submit(botId);
    }
    return saved;
  }

  /** Meta only delivers a WABA's webhooks to subscribed apps, so binding a WABA without this
   *  leaves the bot CONNECTED with no inbound. Best-effort: the setting is saved either way and
   *  the subscription health check retries. */
  private void subscribeToWaba(String wabaId, BotId botId) {
    try {
      wabaSubscription.subscribeApp(wabaId);
    } catch (RuntimeException ex) {
      log.log(
          Level.WARNING,
          "[settings] failed to subscribe app to WABA " + wabaId + " for bot " + botId.value()
              + "; the subscription health check will retry",
          ex);
    }
  }

  private void remember(Bot bot, Source source, Instant now) {
    var recent = versions.recent(bot.id(), 1);
    if (!recent.isEmpty() && recent.getFirst().body().equals(bot.personality())) {
      // A previous attempt wrote history but failed to save the bot.
      InstructionVersion previous = recent.getFirst();
      if (previous.source() != source) versions.replaceSource(bot.id(), previous.id(), source);
      return;
    }
    versions.insert(new InstructionVersion(ids.newId(), bot.id(), bot.personality(), source, now));
  }

  private void validate(Command command) {
    if (command.emailAllowlist() instanceof Patch.Set<List<Email>>(List<Email> emails)
        && emails.size() > MAX_EMAIL_ALLOWLIST) {
      throw new IllegalArgumentException(
          "emailAllowlist must contain at most " + MAX_EMAIL_ALLOWLIST + " entries");
    }
  }

  private void apply(Command command, Bot bot, Instant now) {
    onSet(command.name(), value -> bot.rename(value, now));
    if (command.avatarPet() instanceof Patch.Set<PetLook>(PetLook pet)) {
      // The pet's JPEG render rides in avatarUrl; choosePet refuses anything else.
      String render = command.avatarUrl() instanceof Patch.Set<String>(String value) ? value : null;
      bot.choosePet(pet, render, now);
    } else {
      switch (command.avatarUrl()) {
        case Patch.Set<String>(String value) -> bot.changeAvatar(value, now);
        case Patch.Clear<String> ignored -> bot.changeAvatar(null, now);
        case Patch.Unchanged<String> ignored -> {}
      }
    }
    switch (command.brandColors()) {
      case Patch.Set<BrandColors>(BrandColors value) -> bot.setBrandColors(value, now);
      case Patch.Clear<BrandColors> ignored -> bot.setBrandColors(null, now);
      case Patch.Unchanged<BrandColors> ignored -> {}
    }
    onSet(command.replyMode(), value -> bot.changeReplyMode(value, now));
    onSet(command.whitelistNumbers(), value -> bot.replaceWhitelist(value, now));
    switch (command.dailyMessageLimit()) {
      case Patch.Set<Integer>(Integer value) -> bot.setDailyMessageLimit(value, now);
      case Patch.Clear<Integer> ignored -> bot.clearDailyMessageLimit(now);
      case Patch.Unchanged<Integer> ignored -> {}
    }
    onSet(command.language(), value -> bot.setLanguage(value, now));
    onSet(command.timezone(), value -> bot.setTimezone(value, now));
    onSet(command.businessProfile(), value -> bot.setBusinessProfile(value, now));
    if (!command.profileChanges().isEmpty()) {
      bot.setBusinessProfile(ManagerSettings.merge(bot.businessProfile(), command.profileChanges()), now);
    }
    if (!productFlavor.botIdentityLocked()) {
      onSet(command.category(), value -> bot.setCategory(value, now));
    }
    switch (command.notificationEmail()) {
      case Patch.Set<Email>(Email value) -> bot.setNotificationEmail(value, now);
      case Patch.Clear<Email> ignored -> bot.setNotificationEmail(null, now);
      case Patch.Unchanged<Email> ignored -> {}
    }
    onSet(command.emailAllowlist(), value -> bot.replaceEmailAllowlist(value, now));
    switch (command.whatsappBusinessAccountId()) {
      case Patch.Set<String>(String value) -> bot.setWhatsappBusinessAccountId(value, now);
      case Patch.Clear<String> ignored -> bot.setWhatsappBusinessAccountId(null, now);
      case Patch.Unchanged<String> ignored -> {}
    }
  }

  private static <T> void onSet(Patch<T> patch, Consumer<T> action) {
    if (patch instanceof Patch.Set<T>(T value)) {
      action.accept(value);
    }
  }
}
