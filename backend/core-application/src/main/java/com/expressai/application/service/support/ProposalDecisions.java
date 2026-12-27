package com.expressai.application.service.support;

import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.AssistantProposal.Status;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.enums.ConversationChannel;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import org.springframework.stereotype.Component;

/** Non-executing decisions can also be made during delivery or teardown, without the agent. */
@Component
public class ProposalDecisions {
  private static final Logger log = Logger.getLogger(ProposalDecisions.class.getName());

  private final AssistantProposalRepository proposals;
  private final OwnerActionLogRepository actionLog;
  private final IdGenerator ids;

  public ProposalDecisions(AssistantProposalRepository proposals,
      OwnerActionLogRepository actionLog, IdGenerator ids) {
    this.proposals = proposals;
    this.actionLog = actionLog;
    this.ids = ids;
  }

  public List<AssistantProposal> waiting(Conversation thread, Instant now) {
    List<AssistantProposal> waiting = new ArrayList<>();
    for (AssistantProposal proposal : proposals.findPendingByThread(thread.id())) {
      if (!proposal.botId().equals(thread.botId())
          || !proposal.ownerConversationId().equals(thread.id())) continue;
      if (proposal.expiresAt().isAfter(now)) {
        waiting.add(proposal);
      } else {
        expire(proposal, now);
      }
    }
    return waiting;
  }

  public int declineWhatsapp(Bot bot, Conversation thread, Instant now) {
    if ((!thread.isManager() && thread.channel() != ConversationChannel.WHATSAPP) || !thread.isOwnerAdmin()
        || !thread.botId().equals(bot.id())) return 0;
    int count = 0;
    for (AssistantProposal proposal : waiting(thread, now)) {
      if (decline(proposal, now)) count++;
    }
    return count;
  }

  public boolean decline(AssistantProposal proposal, Instant now) {
    if (!proposals.decide(proposal.id(), Status.CANCELLED, now)) return false;
    record(proposal, OwnerActionRecord.Status.CANCELLED, null, now);
    return true;
  }

  public boolean expire(AssistantProposal proposal, Instant now) {
    if (!proposals.decide(proposal.id(), Status.EXPIRED, now)) return false;
    record(proposal, OwnerActionRecord.Status.EXPIRED, null, now);
    return true;
  }

  public void record(AssistantProposal proposal, OwnerActionRecord.Status status, String detail,
      Instant at) {
    try {
      actionLog.append(new OwnerActionRecord(ids.newId(), proposal.ownerConversationId(),
          proposal.kind().tool(), proposal.summary(), status, detail, at));
    } catch (RuntimeException ex) {
      log.warning("[proposals] ledger failed proposal=" + proposal.id() + " status=" + status
          + " cause=" + ex.getClass().getSimpleName());
    }
  }
}
