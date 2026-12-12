package com.expressai.application.service;

import com.expressai.application.port.in.ManageBotSurveyUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.WhatsappCommandGateway;
import com.expressai.application.port.out.WhatsappFlowGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.SurveySettings;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Owns each survey's flow lifecycle. On save, a new flow is published on the bot's WABA whenever
 * that survey's questions changed (or none was ever published); published flows are immutable, so
 * the previous flow is deprecated, best-effort, once its replacement is live. Message chrome
 * (trigger command, CTA, header/body, name) changes without touching the flow. Emptying the
 * questions — or deleting the survey — retires its flow.
 *
 * <p>Every mutation also re-syncs the phone number's "/" autocomplete commands (best-effort):
 * sendable surveys are advertised under their trigger command, retired/renamed triggers are
 * dropped, and commands registered outside the platform (e.g. "menu") are preserved.
 */
@Service
public final class ManageBotSurveyService implements ManageBotSurveyUseCase {

  private final BotRepository bots;
  private final WhatsappFlowGateway flows;
  private final WhatsappCommandGateway commands;
  private final IdGenerator ids;
  private final Clock clock;

  public ManageBotSurveyService(
      BotRepository bots,
      WhatsappFlowGateway flows,
      WhatsappCommandGateway commands,
      IdGenerator ids,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.flows = Objects.requireNonNull(flows, "flows");
    this.commands = Objects.requireNonNull(commands, "commands");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public List<SurveySettings> list(Query query) {
    return requireOwnedBot(query.botId(), query.requesterId()).surveys();
  }

  @Override
  public SurveySettings create(Command command) {
    Bot bot = requireSurveyBot(command.botId(), command.requesterId());
    SurveySettings incoming = command.settings().withId(ids.newId());
    SurveySettings prepared = withPublishedFlow(bot, incoming, null);
    bot.putSurvey(prepared, clock.now());
    bots.save(bot);
    syncCommandsQuietly(bot, Set.of());
    return prepared;
  }

  @Override
  public SurveySettings update(SurveyCommand command) {
    Bot bot = requireSurveyBot(command.botId(), command.requesterId());
    SurveySettings current = bot.surveyById(command.surveyId())
        .orElseThrow(() -> new IllegalArgumentException("unknown survey: " + command.surveyId()));
    SurveySettings incoming =
        Objects.requireNonNull(command.settings(), "settings").withId(current.id());
    SurveySettings prepared = withPublishedFlow(bot, incoming, current);
    bot.putSurvey(prepared, clock.now());
    bots.save(bot);
    syncCommandsQuietly(bot, Set.of(current.triggerCommand()));
    return prepared;
  }

  @Override
  public void delete(SurveyCommand command) {
    Bot bot = requireSurveyBot(command.botId(), command.requesterId());
    bot.removeSurvey(command.surveyId(), clock.now()).ifPresent(removed -> {
      if (removed.flowId() != null) {
        deprecateQuietly(removed.flowId());
      }
      bots.save(bot);
      syncCommandsQuietly(bot, Set.of(removed.triggerCommand()));
    });
  }

  /** Applies the flow lifecycle to a submission: reuses the current flow when the questions are
   *  unchanged, publishes a replacement (deprecating the old) when they changed, and retires the
   *  flow when the questions were emptied. */
  private SurveySettings withPublishedFlow(Bot bot, SurveySettings incoming, SurveySettings current) {
    String flowId = current == null ? null : current.flowId();
    String flowScreen = current == null ? null : current.flowScreen();

    if (incoming.questions().isEmpty()) {
      if (flowId != null) {
        deprecateQuietly(flowId);
        flowId = null;
        flowScreen = null;
      }
    } else if (flowId == null || !incoming.questions().equals(current.questions())) {
      String wabaId = bot.whatsappBusinessAccountId().orElseThrow(() -> new IllegalArgumentException(
          "Connect the bot to WhatsApp first — publishing a survey needs its Business Account"));
      boolean english = bot.language() != null
          && bot.language().toLowerCase(Locale.ROOT).startsWith("en");
      WhatsappFlowGateway.PublishedFlow published = flows.publishSurveyFlow(
          new WhatsappFlowGateway.PublishSurveyFlowCommand(
              wabaId,
              flowName(bot),
              english ? "Survey" : "Encuesta",
              english ? "Submit" : "Enviar",
              bot.language(),
              incoming.questions()));
      if (flowId != null) {
        deprecateQuietly(flowId);
      }
      flowId = published.id();
      flowScreen = published.screen();
    }
    return incoming.withFlow(flowId, flowScreen);
  }

  private Bot requireOwnedBot(BotId botId, UserId requesterId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    return bot;
  }

  /** Fail before any Graph API call — the domain mutators would also reject a bot without the
   *  capability, but only after the flow had already been published on the WABA. */
  private Bot requireSurveyBot(BotId botId, UserId requesterId) {
    Bot bot = requireOwnedBot(botId, requesterId);
    if (!bot.hasCapability(Bot.CAPABILITY_SURVEYS)) {
      throw new CapabilityNotProvisionedException(bot.id(), Bot.CAPABILITY_SURVEYS);
    }
    return bot;
  }

  /** Unique-enough internal name shown in WhatsApp Manager, versioned by publish time. */
  private String flowName(Bot bot) {
    String id = bot.id().value().replace("-", "");
    String suffix = id.length() > 8 ? id.substring(id.length() - 8) : id;
    return "expressai_survey_" + suffix + "_" + clock.now().getEpochSecond();
  }

  /** The old flow is already replaced in our config; failing to deprecate it on Meta's side must
   *  not fail the save (a stale published flow is harmless — nothing sends it anymore). */
  private void deprecateQuietly(String flowId) {
    try {
      flows.deprecateFlow(flowId);
    } catch (RuntimeException ignored) {
      // Best-effort cleanup.
    }
  }

  /** Re-syncs the phone number's "/" autocomplete with the bot's surveys: commands owned by the
   *  surveys (current triggers plus any just retired/renamed ones) are rebuilt from scratch —
   *  every sendable survey advertised under its trigger, with the survey name as description —
   *  while commands registered outside the platform (e.g. "menu") are preserved untouched. The
   *  menu is a UI hint only, so a Graph hiccup here must never fail the save. */
  private void syncCommandsQuietly(Bot bot, Set<String> retiredTriggers) {
    String phoneNumberId = bot.whatsappPhoneNumberId().orElse(null);
    if (phoneNumberId == null) {
      return;
    }
    try {
      Set<String> owned = new HashSet<>();
      for (String trigger : retiredTriggers) {
        owned.add(commandName(trigger));
      }
      for (SurveySettings survey : bot.surveys()) {
        owned.add(commandName(survey.triggerCommand()));
      }
      List<WhatsappCommandGateway.Command> target = new ArrayList<>();
      for (WhatsappCommandGateway.Command existing : commands.listCommands(phoneNumberId)) {
        if (!owned.contains(existing.name().toLowerCase(Locale.ROOT))) {
          target.add(existing);
        }
      }
      for (SurveySettings survey : bot.surveys()) {
        if (survey.ready()) {
          target.add(new WhatsappCommandGateway.Command(
              commandName(survey.triggerCommand()), survey.name()));
        }
      }
      commands.replaceCommands(phoneNumberId, target);
    } catch (RuntimeException ignored) {
      // Best-effort: the autocomplete hint lags, but the trigger itself keeps working.
    }
  }

  /** WhatsApp registers command names without the leading slash, lowercase by convention. */
  private static String commandName(String trigger) {
    String name = trigger.startsWith("/") ? trigger.substring(1) : trigger;
    return name.toLowerCase(Locale.ROOT);
  }
}
