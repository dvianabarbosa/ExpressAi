package com.expressai.application.service;

import static com.expressai.application.service.DashboardActions.require;

import com.expressai.application.plan.PlanResolver;
import com.expressai.application.port.in.ExecuteOwnerActionUseCase.Outcome;
import com.expressai.application.port.in.FetchConversationMediaUseCase.MediaContent;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.OwnerAiGateway.ToolCall;
import com.expressai.application.service.DashboardActions.Level;
import com.expressai.application.service.DashboardChanges.Change;
import com.expressai.application.service.support.LinkTokens;
import com.expressai.application.service.support.ManagerText;
import com.expressai.application.service.support.OwnerLines;
import com.expressai.application.service.support.ProposalDecisions;
import com.expressai.application.service.support.ProposalDrafts;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerActionRecord.Status;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.logging.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public final class DashboardTools {
  private static final Logger log = Logger.getLogger(DashboardTools.class.getName());
  static final String REFUSED = "Error: unavailable action, arguments or target.";
  static final String OVERFLOW = "Error: dashboard only. ";
  static final int SUMMARY_LIMIT = 3900;
  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final OwnerLines lines;
  private final PlanResolver plans;
  private final DashboardReads reads;
  private final DashboardChanges changes;
  private final DashboardOperations operations;
  private final ProposalDrafts drafts;
  private final Clock clock;
  private final String base;

  public DashboardTools(BotRepository bots, ConversationRepository conversations, OwnerLines lines,
      PlanResolver plans, DashboardReads reads, DashboardChanges changes, DashboardOperations operations, ProposalDrafts drafts,
      Clock clock, @Value("${expressai.app.base-url}") String base) {
    this.bots = bots;
    this.conversations = conversations;
    this.lines = lines;
    this.plans = plans;
    this.reads = reads;
    this.changes = changes;
    this.operations = operations;
    this.drafts = drafts;
    this.clock = clock;
    this.base = base;
  }

  /** Where it failed, never the failure's text: that can quote a message or a phone number. */
  private static void failed(String what, RuntimeException failure) {
    StackTraceElement[] trace = failure.getStackTrace();
    log.warning("[dashboard-tools] refused " + what + " cause=" + failure.getClass().getSimpleName()
        + " at=" + (trace.length == 0 ? "unknown" : trace[0]));
  }

  private record Scope(Bot bot, Conversation thread, String generation) {}

  private Scope scope(Bot resolved, ConversationId threadId) {
    Conversation thread = conversations.findById(threadId).filter(t -> t.id().equals(threadId)
        && t.isOwnerAdmin() && t.botId().equals(resolved.id())).orElseThrow();
    Bot bot = bots.findById(thread.botId()).filter(b -> b.id().equals(thread.botId())
        && b.ownerId().equals(resolved.ownerId())).orElseThrow();
    String generation = switch (thread.channel()) {
      case DASHBOARD -> {
        require(thread.jid().equals(WhatsappJid.ofDashboard(bot.id().value())));
        yield "dashboard";
      }
      case MANAGER -> lines.manager(bot, thread).orElseThrow().verifiedAt().toString();
      case WHATSAPP -> {
        require(!bot.inboundRelayOnly() && lines.bound(bot, thread));
        yield bot.adminPhoneVerifiedAt().orElseThrow().toString();
      }
      default -> throw new IllegalArgumentException();
    };
    return new Scope(bot, thread, hash(bot.ownerId(), bot.id(), thread.id(), thread.channel(),
        thread.jid().value(), generation, thread.channel() == ConversationChannel.WHATSAPP
            ? bot.whatsappPhoneNumberId().orElseThrow() : ""));
  }

  public String dispatch(Bot resolved, Conversation acting, ToolCall call, BooleanSupplier live,
      Consumer<AssistantProposal> staged) {
    try {
      require(live.getAsBoolean() && acting.isOwnerAdmin() && resolved.id().equals(acting.botId()));
      Scope start = scope(resolved, acting.id());
      require(start.thread().jid().equals(acting.jid()) && start.thread().channel() == acting.channel());
      var input = call.args();
      if ("dashboard_actions".equals(call.name()) || "dashboard_link".equals(call.name())) {
        require(input.keySet().equals(Set.of("area")));
        String area = (String) input.get("area");
        return "dashboard_link".equals(call.name()) ? DashboardActions.link(base, start.bot(), area)
            : DashboardActions.discover(area);
      }
      require(input.keySet().equals(Set.of("action", "args")));
      var action = DashboardActions.resolve(input.get("action"));
      var args = action.normalize(input.get("args"));
      if ("dashboard_read".equals(call.name())) {
        require(action.level == Level.READ);
        if (action == DashboardActions.TEMPLATES) operations.campaigns().exclusive(start.bot());
        if (action == DashboardActions.PRODUCTS) operations.commerce().catalog(start.bot());
        String data = reads.read(start.bot(), action, args);
        require(live.getAsBoolean() && start.generation().equals(scope(resolved, acting.id()).generation()));
        return data;
      }
      require("dashboard_change".equals(call.name()) && action.level != Level.READ);
      var prepare = load(start, action, args);
      return lines.withBotLock(resolved, () -> {
        require(live.getAsBoolean());
        var current = scope(resolved, acting.id());
        require(start.generation().equals(current.generation()));
        Bot bot = current.bot();
        Change change;
        try {
          change = prepare.apply(bot);
        } catch (DashboardRequest.NeedsDashboard unsupported) {
          return OVERFLOW + ManagerText.say(bot.language(),
              "No puedo mostrar el cambio completo aquí. Usa el panel.",
              "I can’t show the whole change here. Use the dashboard.",
              "No puc mostrar el canvi complet ací. Usa el tauler.")
              + "\n" + DashboardActions.link(base, bot, action.area.equals("instagram") ? "instagram_lab" : action.area);
        }
        if (action.level == Level.DIRECT) {
          require(!change.external());
          change.apply();
          return "Done.";
        }
        String summary = summary(bot, change);
        if (summary.length() > SUMMARY_LIMIT || (action == DashboardActions.SEND_MEDIA
            && ((String) args.get("caption")).length() > 1024)) {
          return OVERFLOW + ManagerText.say(bot.language(),
              "No cabe el texto completo. Este cambio no se ha propuesto. Usa el panel.",
              "The full text does not fit. This change was not proposed. Use the dashboard.",
              "No cap el text complet. Este canvi no s’ha proposat. Usa el tauler.")
              + "\n" + DashboardActions.link(base, bot, action.area.equals("instagram") ? "instagram_lab" : action.area);
        }
        String binding = binding(current, action, args);
        var payload = Map.<String, Object>of("action", action.wire(), "args", args,
            "line", current.generation(), "binding", binding,
            "fingerprint", hash(binding, summary, change.version()));
        drafts.stage(bot, current.thread(), AssistantProposal.Kind.DASHBOARD_ACTION, payload,
            summary, clock.now(), staged);
        return "PROPOSED. Await the owner's approval. Nothing has run.";
      });
    } catch (RuntimeException refused) {
      failed("tool=" + call.name(), refused);
      return REFUSED;
    }
  }

  private java.util.function.Function<Bot, Change> load(Scope scope, DashboardActions action,
      Map<String, Object> args) {
    return switch (action) {
      case ADD_CONTACT, RENAME_CONTACT, MUTE_CONTACT, DELETE_CONTACT, PHONE_SYNC, API_KEY_NAMES,
          REPLY, SEND_MEDIA, LABEL, MARKETING_OPT_OUT, DELIVERED, RESET_CONTEXT, REPLACE_MEMORY,
          CLEAR_NOTE, CLEAR_FLAG, HIDE_CONVERSATION, CLEAR_CONVERSATIONS -> {
        MediaContent file = action == DashboardActions.SEND_MEDIA ? changes.download(scope.bot(), args) : null;
        yield bot -> changes.prepare(bot, action, args, file);
      }
      default -> operations.load(scope.bot(), scope.thread(), action, args);
    };
  }

  private static String summary(Bot bot, Change change) {
    return ManagerText.say(bot.language(), "Asistente", "Assistant", "Assistent")
        + " · " + bot.name() + "\n" + change.summary();
  }

  private String binding(Scope scope, DashboardActions action, Map<String, Object> args) {
    Bot bot = scope.bot();
    String binding = hash(scope.generation(), bot.name(), bot.language(),
        bot.whatsappPhoneNumberId(), bot.instagramUserId(), bot.instagramConnectedAt(),
        plans.effectivePlan(bot.ownerId()).name(), action.wire());
    // JSONB reorders object keys. Bind each field in catalogue order, including each fact pair.
    for (String field : action.fields) {
      Object value = args.get(field);
      if (field.equals("facts") && value instanceof List<?> facts) {
        for (Object item : facts) {
          var fact = (Map<?, ?>) item;
          binding = hash(binding, field, fact.get("key"), fact.get("value"));
        }
      } else if (value instanceof List<?> items) {
        binding = hash(binding, field, items.size());
        for (Object item : items) binding = hash(binding, item);
      } else {
        binding = hash(binding, field, value);
      }
    }
    return binding;
  }

  static String hash(Object... fields) {
    StringBuilder data = new StringBuilder();
    for (Object field : fields) {
      String value = field.toString();
      data.append(value.length()).append(':').append(value);
    }
    return LinkTokens.sha256Hex(data.toString());
  }

  boolean sameLine(Bot resolved, AssistantProposal proposal) {
    try {
      return scope(resolved, proposal.ownerConversationId()).generation().equals(proposal.text("line"));
    } catch (RuntimeException revoked) {
      return false;
    }
  }

  /** Called only by the winner of the PENDING → EXECUTING transition, after its commit. */
  Outcome execute(Bot resolved, AssistantProposal proposal, ProposalDecisions decisions, Instant approvedAt) {
    Status status = Status.CANCELLED;
    String message;
    try {
      require(proposal.botId().equals(resolved.id()));
      var action = DashboardActions.resolve(proposal.text("action"));
      require(action.level == Level.APPROVAL);
      var args = action.normalize(proposal.payload().get("args"));
      var threadId = proposal.ownerConversationId();
      var before = scope(resolved, threadId);
      require(binding(before, action, args).equals(proposal.text("binding")));
      var prepare = load(before, action, args);
      Change change = lines.withBotLock(resolved, () -> {
        Scope current = scope(resolved, threadId);
        String binding = binding(current, action, args);
        require(binding.equals(proposal.text("binding")) && proposal.expiresAt().isAfter(clock.now()));
        Bot bot = current.bot();
        if (requiresTypedName(action.wire())) {
          if (!typedName(bot, current.thread(), proposal.createdAt(), approvedAt)) throw new NameMissing();
        }
        Change prepared = prepare.apply(bot);
        String summary = summary(bot, prepared);
        require(summary.length() <= SUMMARY_LIMIT && summary.equals(proposal.summary())
            && hash(binding, summary, prepared.version()).equals(proposal.text("fingerprint")));
        prepared.admit().run();
        if (action == DashboardActions.DELETE_ASSISTANT) {
          decisions.record(proposal, Status.EXECUTED, null, clock.now());
        }
        if (!prepared.external()) prepared.apply();
        return prepared;
      });
      if (change.external()) {
        status = Status.UNKNOWN;
        change.apply();
      }
      status = Status.EXECUTED;
      message = change.result().isEmpty()
          ? ManagerText.say(resolved.language(), "Hecho.", "Done.", "Fet.") : change.result();
    } catch (RuntimeException failure) {
      failed("proposal=" + proposal.id() + " unknown=" + (status == Status.UNKNOWN), failure);
      message = status == Status.UNKNOWN
          ? ManagerText.say(resolved.language(), "Resultado desconocido. Compruébalo antes de repetir.",
              "Outcome unknown. Check before repeating.", "Resultat desconegut. Comprova’l abans de repetir.")
          : failure instanceof NameMissing
          ? ManagerText.say(resolved.language(), "No se ejecutó. Falta escribir el nombre antes de aprobar. Pídelo otra vez.",
              "Not run. The name has to be typed before approving. Ask for it again.",
              "No s’ha executat. Cal escriure el nom abans d’aprovar. Demana-ho una altra vegada.")
          : ManagerText.say(resolved.language(), "No se ejecutó. La propuesta cambió o ya no es válida.",
              "Not run. The proposal changed or is no longer valid.",
              "No s’ha executat. La proposta ha canviat o ja no és vàlida.");
    }
    if (status != Status.EXECUTED || !"delete_assistant".equals(proposal.text("action"))) {
      decisions.record(proposal, status, status == Status.EXECUTED ? null : message, clock.now());
    }
    return new Outcome(status == Status.EXECUTED, message);
  }

  private static final class NameMissing extends RuntimeException {}

  static boolean requiresTypedName(String action) {
    return "clear_conversations".equals(action) || "delete_assistant".equals(action);
  }

  static String confirmationMessage(Bot bot, boolean accepted) {
    return accepted
        ? ManagerText.say(bot.language(), "Nombre confirmado. Falta aprobar.",
            "Name confirmed. Approval still required.", "Nom confirmat. Falta aprovar.")
        : ManagerText.say(bot.language(), "Nombre no confirmado. Revisa las propuestas pendientes.",
            "Name not confirmed. Check pending proposals.", "Nom no confirmat. Revisa les propostes.");
  }

  static boolean confirmsClear(Bot bot, Conversation thread, String typed,
      List<AssistantProposal> waiting, Instant now) {
    if (!typed.equals("/clear " + bot.name()) || waiting.size() != 1) return false;
    var proposal = waiting.getFirst();
    return proposal.kind() == AssistantProposal.Kind.DASHBOARD_ACTION
        && proposal.status() == AssistantProposal.Status.PENDING
        && proposal.botId().equals(bot.id()) && proposal.ownerConversationId().equals(thread.id())
        && proposal.expiresAt().isAfter(now) && requiresTypedName(proposal.text("action"));
  }

  static boolean typedName(Bot bot, Conversation thread, Instant created, Instant now) {
    return thread.messages().stream().anyMatch(m -> m.role() == MessageRole.USER
        && m.origin().orElse(null) == MessageOrigin.DELETE_NAME && m.conversationId().equals(thread.id())
        && m.createdAt().isAfter(created) && !m.createdAt().isAfter(now)
        && m.createdAt().isAfter(now.minusSeconds(600)) && m.content().equals("/clear " + bot.name()));
  }
}
