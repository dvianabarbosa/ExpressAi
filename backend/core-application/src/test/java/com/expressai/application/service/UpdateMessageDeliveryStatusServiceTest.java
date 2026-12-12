package com.expressai.application.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.expressai.application.port.in.UpdateMessageDeliveryStatusUseCase.Command;
import com.expressai.application.port.out.BroadcastRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.enums.MessageDeliveryStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UpdateMessageDeliveryStatusServiceTest {

  private ConversationRepository conversations;
  private BroadcastRepository broadcasts;
  private UpdateMessageDeliveryStatusService service;

  @BeforeEach
  void setUp() {
    conversations = mock(ConversationRepository.class);
    broadcasts = mock(BroadcastRepository.class);
    service = new UpdateMessageDeliveryStatusService(conversations, broadcasts);
  }

  @Test
  void updatesBothConversationMessageAndBroadcastRecipient() {
    service.update(new Command("wamid_1", MessageDeliveryStatus.READ, null));

    verify(conversations).updateDeliveryStatusByWabaMessageId("wamid_1", MessageDeliveryStatus.READ, null);
    verify(broadcasts).updateRecipientStatusByWabaMessageId("wamid_1", MessageDeliveryStatus.READ, null);
  }

  @Test
  void ignoresIncompleteEvents() {
    service.update(new Command(null, MessageDeliveryStatus.READ, null));
    verifyNoInteractions(conversations, broadcasts);
  }
}
