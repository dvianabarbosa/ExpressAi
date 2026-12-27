package com.expressai.application.service.support;

import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotKnowledgeEntry;
import com.expressai.domain.entity.Conversation;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Turns what the assistant wants to do into a card the owner approves. Nothing here runs
 *  anything. */
@Component
public class ProposalDrafts {

  static final String STAGED = "PROPOSED. The owner will see Approve and Decline in this chat. "
      + "Nothing happens until they approve. Never say it was done.\n";

  private final AssistantProposalRepository proposals;
  private final IdGenerator ids;

  public ProposalDrafts(AssistantProposalRepository proposals, IdGenerator ids) {
    this.proposals = Objects.requireNonNull(proposals);
    this.ids = Objects.requireNonNull(ids);
  }

  public String stage(Bot bot, Conversation ownerThread, AssistantProposal.Kind kind,
      Map<String, Object> payload, String summary, Instant now, Consumer<AssistantProposal> staged) {
    for (AssistantProposal pending : proposals.findPendingByThread(ownerThread.id())) {
      if (pending.botId().equals(bot.id()) && pending.ownerConversationId().equals(ownerThread.id())
          && pending.expiresAt().isAfter(now) && pending.kind() == kind
          && pending.summary().equals(summary) && pending.payload().equals(payload)) {
        staged.accept(pending);
        return "That exact proposal is already waiting for the owner."
            + (kind.instructions() ? "\nproposalId=" + pending.id() + "\n" + summary : "");
      }
    }
    AssistantProposal proposal = AssistantProposal.pending(
        ids.newId(), bot.id(), ownerThread.id(), kind, payload, summary, now);
    proposals.insert(proposal);
    staged.accept(proposal);
    return STAGED + (kind.instructions() ? "proposalId=" + proposal.id() + "\n" : "") + summary;
  }

  public String knowledgeEntry(Bot bot, Conversation ownerThread, Map<String, Object> args,
      Instant now, Consumer<AssistantProposal> staged) {
    String title = text(args, "title");
    String body = text(args, "body");
    if (title.isEmpty() || body.isEmpty()) {
      return "Error: title and body are required.";
    }
    if (title.length() > BotKnowledgeEntry.TITLE_MAX_LENGTH
        || body.length() > BotKnowledgeEntry.BODY_MAX_LENGTH) {
      return "Error: the title is at most " + BotKnowledgeEntry.TITLE_MAX_LENGTH
          + " characters and the body " + BotKnowledgeEntry.BODY_MAX_LENGTH + ".";
    }
    String heading = "en".equalsIgnoreCase(bot.language()) ? "📚 Add to my knowledge: "
        : "📚 Añadir a lo que sé: ";
    return stage(bot, ownerThread, AssistantProposal.Kind.ADD_KNOWLEDGE_ENTRY,
        Map.of("title", title, "body", body), heading + title + "\n\n" + body, now, staged);
  }

  public String automationChange(Bot bot, Conversation ownerThread, Map<String, Object> args,
      Instant now, Consumer<AssistantProposal> staged) {
    String key = text(args, "key");
    if (key.isEmpty() || !(args.get("values") instanceof Map<?, ?> raw) || raw.isEmpty()) {
      return "Error: key and values are required.";
    }
    Map<String, Object> values = new LinkedHashMap<>();
    raw.forEach((k, v) -> values.put(String.valueOf(k), v));
    String heading = "en".equalsIgnoreCase(bot.language()) ? "⚙️ Change the automation "
        : "⚙️ Cambiar la automatización ";
    String changes = values.entrySet().stream()
        .map(e -> e.getKey() + " = " + e.getValue())
        .collect(Collectors.joining("\n"));
    return stage(bot, ownerThread, AssistantProposal.Kind.CONFIGURE_AUTOMATION,
        Map.of("key", key, "values", values), heading + key + ":\n" + changes, now, staged);
  }

  private static String text(Map<String, Object> args, String key) {
    Object value = args.get(key);
    return value == null ? "" : String.valueOf(value).strip();
  }

  /** Chat only. A later "show me first" needs the id even though tool outcomes are transient. */
  public String pendingInstructions(Bot bot, Conversation thread, Instant now) {
    try {
      return pendingIds(bot, thread, now);
    } catch (RuntimeException ex) {
      System.getLogger(ProposalDrafts.class.getName()).log(System.Logger.Level.WARNING,
          "[proposals] lookup failed bot={0} cause={1}", bot.id().value(), ex.getClass().getSimpleName());
      return "\nPending instruction proposals unavailable. Do not guess ids.";
    }
  }

  private String pendingIds(Bot bot, Conversation thread, Instant now) {
    return proposals.findPendingByThread(thread.id()).stream()
        .filter(p -> p.botId().equals(bot.id()) && p.ownerConversationId().equals(thread.id())
            && p.kind().instructions() && p.expiresAt().isAfter(now))
        .map(p -> "\nPending " + p.kind() + " proposalId=" + p.id() + " created="
            + p.createdAt().atZone(OwnerAgentToolkit.businessZone(bot)))
        .collect(Collectors.joining());
  }
}
