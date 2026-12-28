package com.expressai.application.service;

import com.expressai.application.service.support.OwnerLines;
import com.expressai.application.port.in.AssistantProposalUseCase;
import com.expressai.application.port.in.ConfigureAutomationUseCase;
import com.expressai.application.port.in.ExecuteOwnerActionUseCase;
import com.expressai.application.port.in.UpdateBotSettingsUseCase;
import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.BotKnowledgeEntryRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.application.service.support.ManagerSettings;
import com.expressai.application.service.support.ProposalDecisions;
import com.expressai.domain.entity.AssistantProposal.Status;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotKnowledgeEntry;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.InstructionVersion.Source;
import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.entity.PendingOwnerAction;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.AssistantNotFoundException;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

@Service
public class AssistantProposalService implements AssistantProposalUseCase {

  private static final Logger log = Logger.getLogger(AssistantProposalService.class.getName());

  private final OwnerLines lines;
  private final DashboardTools dashboard;
  private final BotRepository bots;
  private final AssistantProposalRepository proposals;
  private final BotKnowledgeEntryRepository entries;
  private final ExecuteOwnerActionUseCase ownerActions;
  private final ConfigureAutomationUseCase automations;
  private final ProposalDecisions decisions;
  private final ConversationRepository conversations;
  private final OwnerThreadMessenger messenger;
  private final IdGenerator ids;
  private final Clock clock;
  private final UpdateBotSettingsUseCase settings;

  public AssistantProposalService(BotRepository bots, AssistantProposalRepository proposals,
      BotKnowledgeEntryRepository entries, ExecuteOwnerActionUseCase ownerActions,
      ConfigureAutomationUseCase automations, ProposalDecisions decisions,
      ConversationRepository conversations, OwnerThreadMessenger messenger, IdGenerator ids,
      Clock clock, UpdateBotSettingsUseCase settings, OwnerLines lines,
      DashboardTools dashboard) {
    this.dashboard = Objects.requireNonNull(dashboard);
    this.lines = lines;
    this.settings = Objects.requireNonNull(settings);
    this.bots = Objects.requireNonNull(bots);
    this.proposals = Objects.requireNonNull(proposals);
    this.entries = Objects.requireNonNull(entries);
    this.ownerActions = Objects.requireNonNull(ownerActions);
    this.automations = Objects.requireNonNull(automations);
    this.decisions = Objects.requireNonNull(decisions);
    this.conversations = Objects.requireNonNull(conversations);
    this.messenger = Objects.requireNonNull(messenger);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public AssistantProposal approve(
      UserId userId, BotId botId, String proposalId, String editedText) {
    Bot bot = owned(userId, botId);
    return approve(bot, dashboardProposal(bot, proposalId), editedText);
  }

  private AssistantProposal approve(Bot bot, AssistantProposal proposal, String editedText) {
    String proposalId = proposal.id();
    Instant now = clock.now();
    requireUnexpired(proposal, now);
    if (editedText != null && !editedText.isBlank()
        && proposal.kind() == AssistantProposal.Kind.ADD_KNOWLEDGE_ENTRY) {
      if (editedText.strip().length() > BotKnowledgeEntry.BODY_MAX_LENGTH) {
        throw new IllegalArgumentException(
            "body must be " + BotKnowledgeEntry.BODY_MAX_LENGTH + " characters or fewer");
      }
      Map<String, Object> payload = new LinkedHashMap<>(proposal.payload());
      payload.put("body", editedText.strip());
      if (proposal.status() == Status.PENDING) {
        // The card and the action log must state what was approved, not what was proposed.
        String summary = proposal.summary();
        String before = proposal.text("body");
        if (summary.endsWith(before)) {
          summary = summary.substring(0, summary.length() - before.length())
              + editedText.strip();
        }
        proposals.updateContent(proposalId, payload, summary);
        proposal = ofBot(bot, proposalId);
      }
    }
    // The compare-and-set is the double-click guard: only one caller gets to execute.
    if (!proposals.decide(proposalId, Status.EXECUTING, now)) {
      throw new AssistantConflictException("proposal_decided", "That proposal was already decided.");
    }
    return finish(bot, proposal, now);
  }

  private AssistantProposal finish(Bot bot, AssistantProposal proposal, Instant now) {
    String proposalId = proposal.id();
    ExecuteOwnerActionUseCase.Outcome outcome = execute(bot, proposal, now);
    if (outcome.ran() && proposal.kind() == AssistantProposal.Kind.DASHBOARD_ACTION
        && "delete_assistant".equals(proposal.text("action"))) {
      // The successful delete cascaded to both the proposal and its delivery thread.
      return new AssistantProposal(proposalId, bot.id(), proposal.ownerConversationId(),
          proposal.kind(), proposal.payload(), proposal.summary(), Status.EXECUTED,
          proposal.createdAt(), proposal.expiresAt(), now);
    }
    proposals.finish(proposalId, outcome.ran() ? Status.EXECUTED : Status.FAILED, clock.now());
    report(bot, proposal, outcome.message());
    return ofBot(bot, proposalId);
  }

  @Override
  public AssistantProposal decline(UserId userId, BotId botId, String proposalId) {
    Bot bot = owned(userId, botId);
    return decline(bot, dashboardProposal(bot, proposalId));
  }

  private AssistantProposal decline(Bot bot, AssistantProposal proposal) {
    Instant now = clock.now();
    requireUnexpired(proposal, now);
    if (!decisions.decline(proposal, now)) {
      throw new AssistantConflictException("proposal_decided", "That proposal was already decided.");
    }
    return ofBot(bot, proposal.id());
  }

  private void requireUnexpired(AssistantProposal proposal, Instant now) {
    if (proposal.status() == Status.EXPIRED || (proposal.status() == Status.PENDING
        && !proposal.expiresAt().isAfter(now))) {
      if (proposal.status() == Status.PENDING) decisions.expire(proposal, now);
      throw new AssistantConflictException("proposal_expired", "That proposal has expired.");
    }
  }

  private AssistantProposal dashboardProposal(Bot bot, String id) {
    AssistantProposal proposal = ofBot(bot, id);
    conversations.findById(proposal.ownerConversationId())
        .filter(c -> c.botId().equals(bot.id()) && c.channel() == ConversationChannel.DASHBOARD)
        .orElseThrow(() -> new AssistantNotFoundException("proposal not found"));
    return proposal;
  }

  @Override
  public boolean settleWhatsapp(BotId botId, WhatsappJid sender, String proposalId, boolean approve,
      Instant verifiedAt) {
    Runnable afterCommit = admitWhatsapp(botId, sender, proposalId, approve, verifiedAt);
    if (afterCommit == null) return false;
    afterCommit.run();
    return true;
  }

  @Override
  public Runnable admitWhatsapp(BotId botId, WhatsappJid sender, String proposalId, boolean approve,
      Instant verifiedAt) {
    if (verifiedAt == null) return null;
    return lines.withBotLock(botId, () -> admit(botId, sender, proposalId, approve, verifiedAt));
  }

  private Runnable admit(BotId botId, WhatsappJid sender, String proposalId, boolean approve,
      Instant verifiedAt) {
    Bot bot = bots.findById(botId).orElse(null);
    if (bot == null || (!sender.isManager() && (bot.inboundRelayOnly()
        || !bot.hasVerifiedAdminPhone()
        || bot.adminPhoneVerifiedAt().filter(verifiedAt::equals).isEmpty()
        || !sender.value().equals(bot.adminPhone().orElseThrow() + "@s.whatsapp.net")))) {
      return null;
    }
    AssistantProposal proposal = proposals.findById(proposalId)
        .filter(p -> p.botId().equals(botId)).orElse(null);
    if (proposal == null) return null;
    Conversation thread = conversations.findById(proposal.ownerConversationId())
        .filter(c -> c.botId().equals(botId) && (sender.isManager()
            ? lines.manager(bot, c).filter(l -> verifiedAt.equals(l.verifiedAt())).isPresent()
            : c.channel() == ConversationChannel.WHATSAPP)
            && c.isOwnerAdmin() && c.jid().equals(sender)).orElse(null);
    if (thread == null) return null;

    boolean en = "en".equalsIgnoreCase(bot.language());
    boolean va = thread.isManager() && "va".equalsIgnoreCase(bot.language());
    String reply;
    try {
      if (approve) {
        Instant now = clock.now();
        requireUnexpired(proposal, now);
        if (!proposals.decide(proposalId, Status.EXECUTING, now)) {
          throw new AssistantConflictException("proposal_decided", "That proposal was already decided.");
        }
        var started = new java.util.concurrent.atomic.AtomicBoolean();
        return () -> {
          if (started.compareAndSet(false, true)) finish(bot, proposal, now);
        };
      }
      decline(bot, proposal);
      reply = en ? "Proposal declined. Nothing changed."
          : va ? "Proposta rebutjada. No ha canviat res."
          : "Propuesta rechazada. No se ha cambiado nada.";
    } catch (AssistantConflictException conflict) {
      reply = "proposal_expired".equals(conflict.code())
          ? (en ? "That proposal expired." : va ? "La proposta ha caducat." : "Esa propuesta ha caducado.")
          : (en ? "Already decided." : va ? "Ja s’ha decidit." : "Ya se ha decidido.");
    }
    String message = reply;
    return () -> messenger.post(bot, thread, message, clock.now(), false);
  }

  @Override
  public int expire() {
    Instant now = clock.now();
    int expired = 0;
    for (AssistantProposal proposal : proposals.findPendingExpiredBy(now)) {
      if (decisions.expire(proposal, now)) {
        expired++;
      }
    }
    return expired;
  }

  private ExecuteOwnerActionUseCase.Outcome execute(
      Bot bot, AssistantProposal proposal, Instant now) {
    if (proposal.kind() == AssistantProposal.Kind.DASHBOARD_ACTION) {
      return dashboard.execute(bot, proposal, decisions, now);
    }
    boolean en = "en".equalsIgnoreCase(bot.language());
    try {
      switch (proposal.kind()) {
        case SEND_EMAIL, REPLY_EMAIL, UPDATE_CALENDAR_EVENT, CANCEL_CALENDAR_EVENT -> {
          // Shared by both surfaces: allowlist rules, the 20-a-day cap (email),
          // the calendar call, and the ledger.
          Map<String, String> args = new LinkedHashMap<>();
          proposal.payload().forEach((k, v) -> args.put(k, v == null ? "" : String.valueOf(v)));
          return ownerActions.run(bot, new PendingOwnerAction(proposal.ownerConversationId(),
              proposal.kind().tool(), args, proposal.summary(), proposal.expiresAt()));
        }
        case EDIT_INSTRUCTIONS, RESTORE_INSTRUCTIONS -> settings.update(
            new UpdateBotSettingsUseCase.Command(bot.ownerId(), bot.id())
                .expectedBaseHash(proposal.text("baseHash"))
                .source(proposal.kind() == AssistantProposal.Kind.RESTORE_INSTRUCTIONS
                    ? Source.RESTORE : Source.MANAGER)
                .personality(proposal.text("result")));
        case CHANGE_SETTINGS -> settings.update(
            ManagerSettings.command(bot, proposal.payload()));
        case CONFIGURE_AUTOMATION -> {
          Map<String, Object> values = new LinkedHashMap<>();
          if (proposal.payload().get("values") instanceof Map<?, ?> raw) {
            raw.forEach((k, v) -> values.put(String.valueOf(k), v));
          }
          automations.configure(new ConfigureAutomationUseCase.Command(
              bot.ownerId(), bot.id(), proposal.text("key"), values));
        }
        case ADD_KNOWLEDGE_ENTRY -> entries.save(new BotKnowledgeEntry(ids.newId(), bot.id(),
            proposal.text("title"), proposal.text("body"), BotKnowledgeEntry.Source.SUPERVISOR,
            now, now));
      }
    } catch (RuntimeException ex) {
      if (proposal.kind().instructions() || proposal.kind() == AssistantProposal.Kind.CHANGE_SETTINGS) {
        // A database exception can quote the row. Never expose it to logs, ledger or owner.
        log.warning("[proposals] failed bot=" + bot.id().value() + " proposal=" + proposal.id()
            + " cause=" + ex.getClass().getSimpleName());
        String message = en ? "I couldn't make the change. Please try again."
            : "No he podido hacer el cambio. Inténtalo de nuevo.";
        if (ex instanceof AssistantConflictException conflict) {
          message = switch (conflict.code()) {
            case "instructions_stale" -> en
                ? "The instructions changed. This proposal is out of date. Please ask me again."
                : "Las instrucciones han cambiado. La propuesta está desactualizada. Pídemelo de nuevo.";
            case "settings_stale" -> en
                ? "Those settings changed. This proposal is out of date. Please ask me again."
                : "Esos ajustes han cambiado. La propuesta está desactualizada. Pídemelo de nuevo.";
            case "instructions_locked" -> en ? "The platform fixes these instructions."
                : "La plataforma fija estas instrucciones.";
            default -> message;
          };
        }
        decisions.record(proposal, OwnerActionRecord.Status.CANCELLED, message, now);
        return new ExecuteOwnerActionUseCase.Outcome(false, message);
      }
      log.log(Level.WARNING, "[proposals] " + proposal.kind() + " failed for bot " + bot.id(), ex);
      decisions.record(proposal, OwnerActionRecord.Status.CANCELLED, ex.getMessage(), now);
      return new ExecuteOwnerActionUseCase.Outcome(false,
          (en ? "Could not do it: " : "No he podido hacerlo: ") + ex.getMessage());
    }
    decisions.record(proposal, OwnerActionRecord.Status.EXECUTED, null, now);
    return new ExecuteOwnerActionUseCase.Outcome(true, en ? "✅ Done." : "✅ Hecho.");
  }

  /** Says how it went in the thread, so the history reads on its own. */
  private void report(Bot bot, AssistantProposal proposal, String message) {
    conversations.findById(proposal.ownerConversationId())
        .filter(thread -> thread.botId().equals(bot.id()) && thread.isOwnerAdmin())
        .filter(thread -> proposal.kind() != AssistantProposal.Kind.DASHBOARD_ACTION
            || dashboard.sameLine(bot, proposal))
        .ifPresent(thread -> messenger.post(bot, thread, message, clock.now(), true));
  }

  private Bot owned(UserId userId, BotId botId) {
    return bots.findById(botId)
        .filter(b -> b.ownerId().equals(userId))
        .orElseThrow(() -> new BotNotFoundException(botId));
  }

  private AssistantProposal ofBot(Bot bot, String proposalId) {
    return proposals.findById(proposalId)
        .filter(p -> p.botId().equals(bot.id()))
        .orElseThrow(() -> new AssistantNotFoundException("proposal not found"));
  }
}
