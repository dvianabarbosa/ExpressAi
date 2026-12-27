package com.expressai.application.service.support;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.ReplyButton;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.id.MessageId;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Sends the stored effect independently of anything the model chose to say about it. */
@Component
public class OwnerProposalButtons {
  public static final String APPROVE = "OWNER_APPROVE:";
  public static final String DECLINE = "OWNER_DECLINE:";
  private static final Logger log = Logger.getLogger(OwnerProposalButtons.class.getName());

  private final OwnerThreadMessenger messenger;
  private final ProposalDecisions decisions;
  private final ProcessedMessageStore processed;
  private final Clock clock;
  private record Shown(Instant at, int messages, Set<MessageId> saidBefore) {}

  /** Proposals whose full text and buttons reached WhatsApp. In memory on purpose: after a restart a
   *  typed YES shows the proposal again instead of approving it. */
  private final Map<String, Shown> shown = Collections.synchronizedMap(new LinkedHashMap<>() {
    @Override protected boolean removeEldestEntry(Map.Entry<String, Shown> eldest) {
      return size() > 500;
    }
  });
  /** An answer this soon was typed before the proposal could be read: this long per WhatsApp message. */
  private static final Duration READING_TIME = Duration.ofSeconds(5);

  public OwnerProposalButtons(OwnerThreadMessenger messenger, ProposalDecisions decisions,
      ProcessedMessageStore processed, Clock clock) {
    this.messenger = messenger;
    this.decisions = decisions;
    this.processed = processed;
    this.clock = clock;
  }

  static List<ReplyButton> buttons(String language, String id) {
    boolean en = "en".equalsIgnoreCase(language);
    boolean va = "va".equalsIgnoreCase(language);
    return List.of(
        new ReplyButton(APPROVE + id, en ? "Approve" : va ? "Aprovar" : "Aprobar"),
        new ReplyButton(DECLINE + id, en ? "Decline" : va ? "Rebutjar" : "Rechazar"));
  }

  /** A typed answer counts only for something the owner has been shown: the proposal is stored
   *  before the turn that sends it has finished. Not once the assistant has said something else
   *  since: a YES then may be answering that. */
  public boolean wasShown(AssistantProposal proposal, Conversation thread, Instant providerTime) {
    Instant now = clock.now();
    if (providerTime == null || providerTime.isAfter(now)
        || providerTime.isBefore(now.minusSeconds(5))) return false;
    Shown last = shown.get(proposal.id());
    return last != null
        && (!thread.isManager() || messenger.latestManagerProposal(thread, proposal.id()))
        && !providerTime.isBefore(last.at().plus(READING_TIME.multipliedBy(last.messages())))
        && last.saidBefore().containsAll(assistantMessages(thread));
  }

  /** By id, not by time: a reply can be stamped with the time of the message it answers. */
  private static Set<MessageId> assistantMessages(Conversation thread) {
    return thread.messages().stream().filter(m -> m.role() == MessageRole.ASSISTANT)
        .map(Message::id).collect(Collectors.toUnmodifiableSet());
  }

  /** A voice answer only points to the existing buttons. Even a failed reminder leaves
   *  the proposal untouched. */
  public void remindAfterVoice(Bot bot, Conversation thread) {
    messenger.post(bot, thread, "en".equalsIgnoreCase(bot.language())
        ? "Please use the buttons on the proposal to approve or decline it."
        : thread.isManager() && "va".equalsIgnoreCase(bot.language())
            ? "Usa els botons de la proposta per a aprovar-la o rebutjar-la."
        : "Usa los botones de la propuesta para aprobarla o rechazarla.", clock.now(), false);
  }

  public void show(Bot bot, Conversation thread, Collection<AssistantProposal> proposals) {
    if (!thread.isManager() && thread.channel() != ConversationChannel.WHATSAPP) return;
    boolean en = "en".equalsIgnoreCase(bot.language());
    boolean va = "va".equalsIgnoreCase(bot.language());
    for (AssistantProposal proposal : proposals) {
      if (!proposal.ownerConversationId().equals(thread.id()) || !proposal.botId().equals(bot.id())) {
        continue;
      }
      try {
        int messages = 1;
        String body = proposal.summary();
        int reserved = messenger.prefixLength(bot, thread);
        if ((thread.isManager() ? body.length() : body.codePointCount(0, body.length())) + reserved > WhatsappGateway.BUTTON_BODY_LIMIT) {
          // A normal WhatsApp text holds 4096 characters. Never split a surrogate pair.
          for (int start = 0; start < body.length();) {
            int end = Math.min(start + 4096 - reserved, body.length());
            if (end < body.length() && Character.isHighSurrogate(body.charAt(end - 1))) end--;
            sent(messenger.send(bot, thread, body.substring(start, end)));
            messages++;
            start = end;
          }
          body = en ? "Approve the proposal above?" : va ? "Aproves la proposta anterior?"
              : "¿Apruebas la propuesta anterior?";
        }
        sent(messenger.sendButtons(bot, thread, body, buttons(bot.language(), proposal.id())));
        shown.put(proposal.id(), new Shown(clock.now(), messages, assistantMessages(thread)));
      } catch (RuntimeException failure) {
        log.log(Level.WARNING, "[proposals] delivery failed proposal=" + proposal.id()
            + " cause=" + failure.getClass().getSimpleName());
        if (decisions.decline(proposal, clock.now())) {
          try {
            messenger.post(bot, thread, en
                ? "I couldn't ask for approval. I cancelled that proposal."
                : va && thread.isManager() ? "No he pogut demanar aprovació. He cancel·lat la proposta."
                : "No he podido pedirte aprobación. He cancelado esa propuesta.", clock.now(), false);
          } catch (RuntimeException unavailable) {
            // Still try the other proposals in this turn.
            log.warning("[proposals] failure notice undelivered proposal=" + proposal.id());
          }
        }
      }
    }
  }

  private void sent(String id) {
    if (id == null || id.isBlank()) throw new IllegalStateException("missing provider id");
    try {
      processed.recordIfAbsent(id);
    } catch (RuntimeException failure) {
      // The provider already accepted the message. Echo tracking cannot undo delivery.
      log.warning("[proposals] echo tracking failed message=" + id);
    }
  }
}
