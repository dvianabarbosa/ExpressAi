package com.expressai.web.bot;

import com.expressai.application.port.in.AssistantProposalUseCase;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.CurrentUser;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bots/{botId}/proposals/{proposalId}")
public class AssistantProposalController {

  public record ApproveRequest(String text) {}

  public record DecisionResponse(String id, String status) {
    static DecisionResponse from(AssistantProposal proposal) {
      return new DecisionResponse(proposal.id(), proposal.status().name());
    }
  }

  private final AssistantProposalUseCase proposals;

  public AssistantProposalController(AssistantProposalUseCase proposals) {
    this.proposals = proposals;
  }

  @PostMapping("/approve")
  public DecisionResponse approve(@CurrentUser UserId userId,
      @PathVariable String botId, @PathVariable String proposalId,
      @RequestBody(required = false) ApproveRequest request) {
    return DecisionResponse.from(proposals.approve(userId, BotId.of(botId), proposalId,
        request == null ? null : request.text()));
  }

  @PostMapping("/decline")
  public DecisionResponse decline(@CurrentUser UserId userId,
      @PathVariable String botId, @PathVariable String proposalId) {
    return DecisionResponse.from(proposals.decline(userId, BotId.of(botId), proposalId));
  }
}
