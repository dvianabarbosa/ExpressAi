package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.WhatsappGateway.ReplyButton;
import org.junit.jupiter.api.Test;

class OwnerProposalButtonsTest {

  @Test
  void valencianAndDefaultLabelsKeepTheSameActionIds() {
    assertThat(OwnerProposalButtons.buttons("va", "p")).containsExactly(
        new ReplyButton("OWNER_APPROVE:p", "Aprovar"), new ReplyButton("OWNER_DECLINE:p", "Rebutjar"));
    assertThat(OwnerProposalButtons.buttons(null, "p")).containsExactly(
        new ReplyButton("OWNER_APPROVE:p", "Aprobar"), new ReplyButton("OWNER_DECLINE:p", "Rechazar"));
  }
}
