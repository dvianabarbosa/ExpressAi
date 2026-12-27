package com.expressai.application.service;

import com.expressai.application.port.in.Patch;
import com.expressai.application.port.in.RefreshWebsiteKnowledgeUseCase;
import com.expressai.application.port.in.UpdateBotSettingsUseCase;
import com.expressai.application.port.out.BotChangeLock;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstructionVersionRepository;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.application.port.out.WabaLookupException;
import com.expressai.application.port.out.WabaPhoneNumberDirectory;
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
  private final BotChangeLock lock;
  private final BotRepository bots;
  private final Clock clock;
  private final ProductFlavorPolicy productFlavor;
  private final RefreshWebsiteKnowledgeUseCase websiteKnowledge;
  private final WabaAppSubscriptionGateway wabaSubscription;
  private final WabaPhoneNumberDirectory wabaNumbers;

  public UpdateBotSettingsService(
      BotRepository bots, Clock clock, ProductFlavorPolicy productFlavor,
      RefreshWebsiteKnowledgeUseCase websiteKnowledge,
      WabaAppSubscriptionGateway wabaSubscription, WabaPhoneNumberDirectory wabaNumbers,
      InstructionVersionRepository versions, IdGenerator ids, BotChangeLock lock) {
    this.lock = Objects.requireNonNull(lock);
    this.versions = Objects.requireNonNull(versions);
    this.ids = Objects.requireNonNull(ids);
    this.bots = Objects.requireNonNull(bots, "bots");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.productFlavor = Objects.requireNonNull(productFlavor, "productFlavor");
    this.websiteKnowledge = Objects.requireNonNull(websiteKnowledge, "websiteKnowledge");
    this.wabaSubscription = Objects.requireNonNull(wabaSubscription, "wabaSubscription");
    this.wabaNumbers = Objects.requireNonNull(wabaNumbers, "wabaNumbers");
  }

  @Override
  public Bot update(Command command) {
    BotId botId = command.botId();
    Instant[] at = new Instant[1];
    String[] wabaBefore = new String[1];
    String provenNumber = proveWaba(command);
    // Load, check, history and save together: two approvals, or an approval and a dashboard save,
    // cannot both pass the check, and history can never disagree with the bot.
    Bot saved = lock.during(botId, () -> {
      Instant now = at[0] = clock.now();
      Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
      bot.assertOwnedBy(command.requesterId());
      validate(command);
      refuseStale(command, bot);
      wabaBefore[0] = bot.whatsappBusinessAccountId().orElse(null);
      if (provenNumber != null && !bot.whatsappPhoneNumberId().filter(provenNumber::equals).isPresent()) {
        throw unprovenWaba();
      }
      apply(command, bot, now);
      changeInstructions(command, bot, now);
      return bots.save(bot);
    });
    String wabaAfter = saved.whatsappBusinessAccountId().orElse(null);
    if (wabaAfter != null && !wabaAfter.equals(wabaBefore[0])) {
      subscribeToWaba(wabaAfter, botId);
    }
    // The setter stamps requestedAt = now only when the website itself changed this call, so
    // this is exactly "a fetch was just queued" — not "a fetch is pending from earlier".
    if (saved.websiteKnowledge().isPending() && at[0].equals(saved.websiteKnowledge().requestedAt())) {
      websiteKnowledge.submit(botId);
    }
    return saved;
  }

  /** Our Meta token reaches every connected account, so an id typed here is only believed when the
   *  bot's own connected number is on it. Asked before the lock: it is a call to Meta.
   *  @return the number that proves it, or null when the id does not change */
  private String proveWaba(Command command) {
    if (!(command.whatsappBusinessAccountId() instanceof Patch.Set<String>(String wabaId))) return null;
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    if (bot.whatsappBusinessAccountId().filter(wabaId::equals).isPresent()) return null;
    String number = bot.whatsappPhoneNumberId().orElseThrow(UpdateBotSettingsService::unprovenWaba);
    boolean holds;
    try {
      holds = wabaNumbers.listPhoneNumbers(wabaId).stream().anyMatch(n -> number.equals(n.id()));
    } catch (WabaLookupException ex) {
      // Meta's words would tell whether somebody else's account exists.
      log.log(Level.WARNING, "[settings] WABA lookup failed for bot " + bot.id().value(), ex);
      throw unprovenWaba();
    }
    if (!holds) throw unprovenWaba();
    return number;
  }

  private static IllegalArgumentException unprovenWaba() {
    return new IllegalArgumentException(
        "Connect this assistant's WhatsApp number first: the account must hold that number.");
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

  private void refuseStale(Command command, Bot bot) {
    if (productFlavor.botIdentityLocked() && command.source() != Source.OWNER) {
      throw new AssistantConflictException("instructions_locked", "Instructions are fixed.");
    }
    if (command.expectedBaseHash() != null
        && !InstructionEdits.hash(bot.personality()).equals(command.expectedBaseHash())) {
      throw new AssistantConflictException("instructions_stale", "Instructions have changed.");
    }
    command.expectedValues().forEach((field, shown) -> {
      if (!ManagerSettings.read(bot, field).equals(shown)) {
        throw new AssistantConflictException("settings_stale", "Settings have changed.");
      }
    });
  }

  private void changeInstructions(Command command, Bot bot, Instant now) {
    if (productFlavor.botIdentityLocked()
        || !(command.personality() instanceof Patch.Set<String>(String next))
        || bot.personality().equals(next)) {
      return;
    }
    if (next == null || next.isBlank()) {
      throw new IllegalArgumentException("personality must not be blank");
    }
    versions.insert(new InstructionVersion(
        ids.newId(), bot.id(), bot.personality(), command.source(), now));
    versions.trim(bot.id(), InstructionVersionRepository.KEEP);
    bot.changePersonality(next, now);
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
