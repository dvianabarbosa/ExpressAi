package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ReplaceCustomerMemoryUseCase;
import com.expressai.application.port.in.ReplaceCustomerMemoryUseCase.Command;
import com.expressai.application.port.in.ReplaceCustomerMemoryUseCase.Entry;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.CustomerMemory;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReplaceCustomerMemoryServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-07T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final ConversationId CONV_ID = ConversationId.of("c-1");
  private static final WhatsappJid JID = WhatsappJid.of("34612345678@s.whatsapp.net");

  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private Clock clock;

  private ReplaceCustomerMemoryUseCase useCase;

  @BeforeEach
  void setUp() {
    useCase = new ReplaceCustomerMemoryService(conversations, bots, clock);
  }

  private Conversation conv() {
    Conversation conv = Conversation.start(CONV_ID, BOT_ID, JID, NOW);
    conv.appendUserMessage(MessageId.of("m1"), "hola", NOW.plusSeconds(1));
    conv.rememberFact("phone", "600", NOW.plusSeconds(2));
    return conv;
  }

  @Test
  void replacesTheWholeMemoryWithoutBumpingUpdatedAt() {
    Conversation conv = conv();
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW.plusSeconds(60));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Conversation saved = useCase.replace(new Command(OWNER, CONV_ID, List.of(
        new Entry("Delivery Address", "Calle Alicante 18"),
        new Entry("allergies", "nuts"))));

    CustomerMemory memory = saved.customerMemory().orElseThrow();
    assertThat(memory.facts()).extracting(CustomerMemory.Fact::key)
        .containsExactly("delivery address", "allergies");
    assertThat(memory.valueOf("phone")).isEmpty();
    assertThat(memory.facts().get(0).updatedAt()).isEqualTo(NOW.plusSeconds(60));
    assertThat(saved.updatedAt()).isEqualTo(NOW.plusSeconds(2));
  }

  @Test
  void emptyListClearsTheMemory() {
    Conversation conv = conv();
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(Bot.create(BOT_ID, OWNER, "Bot", "p", NOW)));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Conversation saved = useCase.replace(new Command(OWNER, CONV_ID, List.of()));

    assertThat(saved.customerMemory()).isEmpty();
  }

  @Test
  void blankValuesAreDroppedRatherThanStored() {
    Conversation conv = conv();
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(Bot.create(BOT_ID, OWNER, "Bot", "p", NOW)));
    when(clock.now()).thenReturn(NOW.plusSeconds(60));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Conversation saved = useCase.replace(new Command(OWNER, CONV_ID, List.of(
        new Entry("name", "Marta"), new Entry("phone", "  "))));

    assertThat(saved.customerMemory().orElseThrow().facts()).hasSize(1);
  }

  @Test
  void rejectsMoreThanTwentyFactsAndOverlongValuesInsteadOfTruncating() {
    Conversation conv = conv();
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(Bot.create(BOT_ID, OWNER, "Bot", "p", NOW)));

    List<Entry> tooMany = new ArrayList<>();
    for (int i = 0; i <= CustomerMemory.MAX_FACTS; i++) tooMany.add(new Entry("k" + i, "v"));
    assertThatThrownBy(() -> useCase.replace(new Command(OWNER, CONV_ID, tooMany)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("20");

    assertThatThrownBy(() -> useCase.replace(new Command(OWNER, CONV_ID,
        List.of(new Entry("notes", "x".repeat(201))))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("200");

    assertThatThrownBy(() -> useCase.replace(new Command(OWNER, CONV_ID,
        List.of(new Entry("k".repeat(41), "v")))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("40");

    assertThatThrownBy(() -> useCase.replace(new Command(OWNER, CONV_ID,
        List.of(new Entry("  ", "v")))))
        .isInstanceOf(IllegalArgumentException.class);

    verify(conversations, never()).save(any());
  }

  @Test
  void unknownConversationIs404AndForeignBotIsOwnershipFailure() {
    when(conversations.findById(CONV_ID)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> useCase.replace(new Command(OWNER, CONV_ID, List.of())))
        .isInstanceOf(ConversationNotFoundException.class);

    Conversation conv = conv();
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(
        Bot.create(BOT_ID, UserId.of("someone-else"), "Bot", "p", NOW)));
    assertThatThrownBy(() -> useCase.replace(new Command(OWNER, CONV_ID, List.of())))
        .isInstanceOf(BotOwnershipException.class);
    verify(conversations, never()).save(any());
  }
}
