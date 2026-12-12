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
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Turns what the assistant wants to do into a card the owner approves. Nothing here runs
 *  anything. */
@Component
public class ProposalDrafts {

  static final String STAGED = "PROPOSED. A card with Approve and Decline is now in the owner's "
      + "dashboard thread; nothing happens until they approve it. Tell them what you proposed and "
      + "never say it was done.\n";

  private final AssistantProposalRepository proposals;
  private final IdGenerator ids;

  public ProposalDrafts(AssistantProposalRepository proposals, IdGenerator ids) {
    this.proposals = Objects.requireNonNull(proposals);
    this.ids = Objects.requireNonNull(ids);
  }

  public String stage(Bot bot, Conversation ownerThread, AssistantProposal.Kind kind,
      Map<String, Object> payload, String summary, Instant now) {
    // A wake that meets the same problem twice must not stack identical cards.
    if (proposals.findPendingByThread(ownerThread.id()).stream()
        .anyMatch(p -> p.kind() == kind && p.summary().equals(summary))) {
      return "That exact proposal is already waiting for the owner.";
    }
    proposals.insert(AssistantProposal.pending(
        ids.newId(), bot.id(), ownerThread.id(), kind, payload, summary, now));
    return STAGED + summary;
  }

  public String knowledgeEntry(Bot bot, Conversation ownerThread, Map<String, Object> args,
      Instant now) {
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
        Map.of("title", title, "body", body), heading + title + "\n\n" + body, now);
  }

  public String automationChange(Bot bot, Conversation ownerThread, Map<String, Object> args,
      Instant now) {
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
        Map.of("key", key, "values", values), heading + key + ":\n" + changes, now);
  }

  private static String text(Map<String, Object> args, String key) {
    Object value = args.get(key);
    return value == null ? "" : String.valueOf(value).strip();
  }
}
