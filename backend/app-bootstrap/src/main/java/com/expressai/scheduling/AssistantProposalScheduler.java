package com.expressai.scheduling;

import com.expressai.application.port.in.AssistantProposalUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Expires proposal cards nobody decided within their seven days. */
@Component
public class AssistantProposalScheduler {

  private final AssistantProposalUseCase proposals;

  public AssistantProposalScheduler(AssistantProposalUseCase proposals) {
    this.proposals = proposals;
  }

  @Scheduled(cron = "${expressai.assistant.proposal-expiry-cron:0 * * * * *}")
  public void expire() {
    proposals.expire();
  }
}
