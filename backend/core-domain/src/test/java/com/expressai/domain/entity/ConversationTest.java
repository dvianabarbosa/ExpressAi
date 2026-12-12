package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConversationTest {

  private static final ConversationId CONV_ID = ConversationId.of("c_1");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final WhatsappJid JID = WhatsappJid.of("5511999999999@s.whatsapp.net");
  private static final Instant NOW = Instant.parse("2026-04-25T10:00:00Z");

  private Conversation newConversation() {
    return Conversation.start(CONV_ID, BOT_ID, JID, NOW);
  }

  @Test
  void newConversationIsEmpty() {
    Conversation conv = newConversation();

    assertThat(conv.id()).isEqualTo(CONV_ID);
    assertThat(conv.botId()).isEqualTo(BOT_ID);
    assertThat(conv.jid()).isEqualTo(JID);
    assertThat(conv.messages()).isEmpty();
  }

  @Test
  void appendUserMessagePersistsItAndUpdatesTimestamp() {
    Conversation conv = newConversation();
    Instant t1 = NOW.plusSeconds(60);

    Message msg = conv.appendUserMessage(MessageId.of("m_1"), "Hi there", t1);

    assertThat(conv.messages()).containsExactly(msg);
    assertThat(msg.role()).isEqualTo(MessageRole.USER);
    assertThat(msg.content()).isEqualTo("Hi there");
    assertThat(conv.updatedAt()).isEqualTo(t1);
  }

  @Test
  void unreadTracksCustomerMessagesAgainstOwnerReads() {
    Conversation conv = newConversation();
    // Empty thread: nothing to read.
    assertThat(conv.hasUnreadForOwner()).isFalse();

    // First customer message with no read marker yet → unread.
    conv.appendUserMessage(MessageId.of("m_1"), "Hola", NOW.plusSeconds(60));
    assertThat(conv.hasUnreadForOwner()).isTrue();

    // Bot replying doesn't clear it — only the owner reading does.
    conv.appendAssistantMessage(MessageId.of("m_2"), "¡Hola!", NOW.plusSeconds(70));
    assertThat(conv.hasUnreadForOwner()).isTrue();

    Instant readAt = NOW.plusSeconds(120);
    conv.markReadByOwner(readAt);
    assertThat(conv.hasUnreadForOwner()).isFalse();
    assertThat(conv.ownerLastReadAt()).contains(readAt);
    // Reading must not re-sort the list: updatedAt untouched.
    assertThat(conv.updatedAt()).isEqualTo(NOW.plusSeconds(70));

    // A newer customer message flips it back; another owner message doesn't.
    conv.appendUserMessage(MessageId.of("m_3"), "¿Precio?", NOW.plusSeconds(180));
    assertThat(conv.hasUnreadForOwner()).isTrue();
  }

  @Test
  void hideMarksConversationHiddenAndUpdatesTimestamp() {
    Conversation conv = newConversation();
    Instant t1 = NOW.plusSeconds(60);

    assertThat(conv.isHidden()).isFalse();
    conv.hide(t1);

    assertThat(conv.isHidden()).isTrue();
    assertThat(conv.hiddenAt()).contains(t1);
    assertThat(conv.updatedAt()).isEqualTo(t1);
  }

  @Test
  void inboundMessageRestoresHiddenConversation() {
    Conversation conv = newConversation();
    conv.hide(NOW.plusSeconds(60));
    assertThat(conv.isHidden()).isTrue();

    conv.appendUserMessage(MessageId.of("m_1"), "I'm back", NOW.plusSeconds(120));

    assertThat(conv.isHidden()).isFalse();
    assertThat(conv.hiddenAt()).isEmpty();
  }

  @Test
  void serviceWindow_emptyConversationIsOutsideWindow() {
    Conversation conv = newConversation();

    assertThat(conv.lastInboundAt()).isEmpty();
    assertThat(conv.withinServiceWindow(NOW)).isFalse();
  }

  @Test
  void serviceWindow_openWhenLastInboundWithin24h() {
    Conversation conv = newConversation();
    Instant inbound = NOW;
    conv.appendUserMessage(MessageId.of("m_1"), "Hi", inbound);
    conv.appendAssistantMessage(MessageId.of("m_2"), "Hello", inbound.plusSeconds(5));

    assertThat(conv.lastInboundAt()).contains(inbound);
    assertThat(conv.withinServiceWindow(inbound.plusSeconds(23 * 3600))).isTrue();
    assertThat(conv.withinServiceWindow(inbound.plus(java.time.Duration.ofHours(24).plusSeconds(1))))
        .isFalse();
  }

  /** Meta's Calling API pricing documentation: the customer service window "starts or refreshes
   *  ... when a WhatsApp user calls you, regardless of if you accept the call or not". A call
   *  leaves no USER message behind, so a first-time phone caller has an empty message history and
   *  would otherwise look permanently outside the window — which is what made the voice channel's
   *  payment-link send skip the check every other business-initiated send in this codebase does. */
  @Test
  void serviceWindow_openWhenTheCounterpartCalledEvenWithNoInboundMessage() {
    Conversation conv = newConversation();
    conv.recordInboundCall(NOW);

    assertThat(conv.lastInboundAt()).isEmpty();
    assertThat(conv.lastInboundCallAt()).contains(NOW);
    assertThat(conv.withinServiceWindow(NOW.plusSeconds(60))).isTrue();
  }

  @Test
  void serviceWindow_aCallOlderThan24hDoesNotKeepTheWindowOpen() {
    Conversation conv = newConversation();
    conv.recordInboundCall(NOW);

    assertThat(conv.withinServiceWindow(NOW.plusSeconds(23 * 3600))).isTrue();
    assertThat(conv.withinServiceWindow(NOW.plus(java.time.Duration.ofHours(24).plusSeconds(1))))
        .isFalse();
  }

  @Test
  void recordInboundCall_neverRewindsTheWindowAndIsNotAnUnreadMarker() {
    Conversation conv = newConversation();
    conv.recordInboundCall(NOW);
    conv.recordInboundCall(NOW.minusSeconds(3600));

    assertThat(conv.lastInboundCallAt()).contains(NOW);
    // A call is not a message: the owner has nothing new to read in the thread from it alone.
    assertThat(conv.hasUnreadForOwner()).isFalse();
  }

  @Test
  void serviceWindow_assistantMessagesDoNotExtendWindow() {
    Conversation conv = newConversation();
    Instant inbound = NOW;
    conv.appendUserMessage(MessageId.of("m_1"), "Hi", inbound);
    // A bot reply 25h later must NOT re-open the window — only inbound USER messages count.
    conv.appendAssistantMessage(MessageId.of("m_2"), "late", inbound.plusSeconds(25 * 3600));

    assertThat(conv.lastInboundAt()).contains(inbound);
    assertThat(conv.withinServiceWindow(inbound.plusSeconds(25 * 3600))).isFalse();
  }

  @Test
  void appendAssistantMessageWorks() {
    Conversation conv = newConversation();
    Instant t1 = NOW.plusSeconds(60);
    Instant t2 = NOW.plusSeconds(70);

    conv.appendUserMessage(MessageId.of("m_1"), "Hi", t1);
    Message reply = conv.appendAssistantMessage(MessageId.of("m_2"), "Hello!", t2);

    assertThat(reply.role()).isEqualTo(MessageRole.ASSISTANT);
    assertThat(conv.messages()).extracting(Message::role)
        .containsExactly(MessageRole.USER, MessageRole.ASSISTANT);
    assertThat(conv.updatedAt()).isEqualTo(t2);
  }

  @Test
  void appendManualAssistantMessageMarksMessageAsManual() {
    Conversation conv = newConversation();

    Message reply = conv.appendManualAssistantMessage(MessageId.of("m_2"), "Human reply", NOW.plusSeconds(1));

    assertThat(reply.role()).isEqualTo(MessageRole.ASSISTANT);
    assertThat(reply.manualReply()).isTrue();
    assertThat(conv.messages()).extracting(Message::manualReply).containsExactly(true);
  }

  @Test
  void blankMessageContentIsRejected() {
    Conversation conv = newConversation();

    assertThatThrownBy(() -> conv.appendUserMessage(MessageId.of("m_1"), "  ", NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> conv.appendAssistantMessage(MessageId.of("m_2"), null, NOW))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void recentMessagesReturnsLastNInChronologicalOrder() {
    Conversation conv = newConversation();
    for (int i = 1; i <= 25; i++) {
      conv.appendUserMessage(MessageId.of("m_" + i), "msg " + i, NOW.plusSeconds(i));
    }

    List<Message> recent = conv.recentMessages(20);

    assertThat(recent).hasSize(20);
    assertThat(recent.get(0).content()).isEqualTo("msg 6");
    assertThat(recent.get(19).content()).isEqualTo("msg 25");
  }

  @Test
  void recordCompletedOrderCheckpointsContextSoOnlyLaterMessagesAreReplayed() {
    Conversation conv = newConversation();
    conv.appendUserMessage(MessageId.of("m1"), "quiero 2 lasanas", NOW.plusSeconds(1));
    conv.appendAssistantMessage(MessageId.of("m2"), "Hecho!", NOW.plusSeconds(2));

    // Operator marks the order delivered → context checkpoint at this instant.
    conv.recordCompletedOrder(NOW.plusSeconds(10));

    // The customer comes back later for a new order.
    conv.appendUserMessage(MessageId.of("m3"), "hola otra vez", NOW.plusSeconds(20));
    conv.appendAssistantMessage(MessageId.of("m4"), "Hola de nuevo!", NOW.plusSeconds(21));

    assertThat(conv.contextCheckpointAt()).contains(NOW.plusSeconds(10));
    // All four messages remain in the conversation (nothing is deleted)...
    assertThat(conv.recentMessages(20)).hasSize(4);
    // ...but the AI only replays the two messages after the checkpoint.
    assertThat(conv.recentMessagesForAiContext(20))
        .extracting(Message::content)
        .containsExactly("hola otra vez", "Hola de nuevo!");
  }

  @Test
  void resetAiContextHidesEarlierMessagesFromTheModelButKeepsThemInTheThread() {
    Conversation conv = newConversation();
    conv.appendUserMessage(MessageId.of("m1"), "cuanto cuesta?", NOW.plusSeconds(1));
    conv.appendAssistantMessage(MessageId.of("m2"), "8 euros", NOW.plusSeconds(2));

    conv.resetAiContext(NOW.plusSeconds(10));

    conv.appendUserMessage(MessageId.of("m3"), "cuanto cuesta?", NOW.plusSeconds(20));

    assertThat(conv.contextCheckpointAt()).contains(NOW.plusSeconds(10));
    assertThat(conv.recentMessages(20)).hasSize(3);
    assertThat(conv.recentMessagesForAiContext(20))
        .extracting(Message::content)
        .containsExactly("cuanto cuesta?");
  }

  @Test
  void resetAiContextLeavesPurchaseHistoryAndListOrderingAlone() {
    Conversation conv = newConversation();
    conv.appendUserMessage(MessageId.of("m1"), "hola", NOW.plusSeconds(1));
    Instant updatedBefore = conv.updatedAt();

    conv.resetAiContext(NOW.plusSeconds(10));

    // Not a purchase: the customer is still a first-time buyer.
    assertThat(conv.completedOrderCount()).isZero();
    assertThat(conv.firstOrderAt()).isEmpty();
    // Not customer activity: the thread must not jump to the top of the list.
    assertThat(conv.updatedAt()).isEqualTo(updatedBefore);
  }

  @Test
  void recentMessagesForAiContextReturnsAllMessagesWhenNoCheckpoint() {
    Conversation conv = newConversation();
    conv.appendUserMessage(MessageId.of("m1"), "hola", NOW.plusSeconds(1));
    conv.appendAssistantMessage(MessageId.of("m2"), "buenas", NOW.plusSeconds(2));

    assertThat(conv.contextCheckpointAt()).isEmpty();
    assertThat(conv.recentMessagesForAiContext(20)).hasSize(2);
  }

  @Test
  void newConversationIsNotBotPaused() {
    Conversation conv = newConversation();

    assertThat(conv.isBotPaused()).isFalse();
    assertThat(conv.botPausedAt()).isEmpty();
  }

  @Test
  void pauseBotMarksConversationPausedAndStampsTime() {
    Conversation conv = newConversation();
    Instant t1 = NOW.plusSeconds(30);

    conv.pauseBot(t1);

    assertThat(conv.isBotPaused()).isTrue();
    assertThat(conv.botPausedAt()).contains(t1);
    assertThat(conv.updatedAt()).isEqualTo(t1);
  }

  @Test
  void resumeBotClearsPausedState() {
    Conversation conv = newConversation();
    conv.pauseBot(NOW.plusSeconds(30));

    conv.resumeBot(NOW.plusSeconds(60));

    assertThat(conv.isBotPaused()).isFalse();
    assertThat(conv.botPausedAt()).isEmpty();
    assertThat(conv.updatedAt()).isEqualTo(NOW.plusSeconds(60));
  }

  @Test
  void manualAssistantMessageAutoPausesBot() {
    Conversation conv = newConversation();
    Instant t1 = NOW.plusSeconds(60);

    conv.appendManualAssistantMessage(MessageId.of("m_1"), "Human reply", t1);

    assertThat(conv.isBotPaused()).isTrue();
    assertThat(conv.botPausedAt()).contains(t1);
  }

  @Test
  void normalAssistantMessageDoesNotResumePausedBot() {
    Conversation conv = newConversation();
    conv.pauseBot(NOW.plusSeconds(10));

    conv.appendAssistantMessage(MessageId.of("m_1"), "auto reply", NOW.plusSeconds(20));

    assertThat(conv.isBotPaused()).isTrue();
  }

  @Test
  void marketingOptOutIsOffByDefaultAndTogglesBothWays() {
    Conversation conv = newConversation();
    assertThat(conv.isMarketingOptedOut()).isFalse();

    conv.optOutOfMarketing(NOW.plusSeconds(10));
    assertThat(conv.isMarketingOptedOut()).isTrue();
    assertThat(conv.marketingOptOutAt()).contains(NOW.plusSeconds(10));

    conv.optIntoMarketing(NOW.plusSeconds(20));
    assertThat(conv.isMarketingOptedOut()).isFalse();
    assertThat(conv.marketingOptOutAt()).isEmpty();
  }

  @Test
  void countUserMessagesSinceMatchesPredicate() {
    Conversation conv = newConversation();
    Instant cutoff = NOW.plusSeconds(100);
    conv.appendUserMessage(MessageId.of("a"), "before", NOW.plusSeconds(50));
    conv.appendUserMessage(MessageId.of("b"), "after1", NOW.plusSeconds(150));
    conv.appendAssistantMessage(MessageId.of("c"), "reply", NOW.plusSeconds(160));
    conv.appendUserMessage(MessageId.of("d"), "after2", NOW.plusSeconds(170));

    assertThat(conv.countUserMessagesSince(cutoff)).isEqualTo(2);
  }
}
