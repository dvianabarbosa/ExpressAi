package com.expressai.application.port.out;

import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface AssistantProposalRepository {

  void insert(AssistantProposal proposal);

  Optional<AssistantProposal> findById(String id);

  /** The thread's proposals, newest first, at most {@code limit}. */
  List<AssistantProposal> findRecentByThread(ConversationId ownerThread, int limit);

  List<AssistantProposal> findPendingByThread(ConversationId ownerThread);

  List<AssistantProposal> findPendingExpiredBy(Instant now);

  /** Compare-and-set out of PENDING. False means someone else decided it first. */
  boolean decide(String id, AssistantProposal.Status to, Instant at);

  /** The final state of an EXECUTING proposal. */
  void finish(String id, AssistantProposal.Status to, Instant at);

  /** Stores the text the owner edited before approving, and the summary that states it. */
  void updateContent(String id, Map<String, Object> payload, String summary);
}
