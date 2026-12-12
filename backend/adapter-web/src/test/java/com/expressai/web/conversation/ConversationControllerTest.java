package com.expressai.web.conversation;

import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.mockito.Mockito.verify;

import com.expressai.application.port.in.ClearBotConversationsUseCase;
import com.expressai.application.port.in.HideConversationUseCase;
import com.expressai.application.port.in.PauseConversationBotUseCase;
import com.expressai.application.port.in.ResumeConversationBotUseCase;
import com.expressai.application.port.in.SendConversationReplyUseCase;
import com.expressai.application.port.in.UpdateConversationDisplayPhoneUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = ConversationController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class ConversationControllerTest {

  private static final UserId USER = UserId.of("u_alice");
  private static final Instant NOW = Instant.parse("2026-04-29T10:00:00Z");

  @Autowired MockMvc mvc;

  @MockitoBean ConversationRepository conversationRepository;
  @MockitoBean BotRepository botRepository;
  @MockitoBean SendConversationReplyUseCase sendConversationReply;
  @MockitoBean com.expressai.application.port.in.SendConversationMediaUseCase sendConversationMedia;
  @MockitoBean com.expressai.application.port.in.FetchConversationMediaUseCase fetchConversationMedia;
  @MockitoBean PauseConversationBotUseCase pauseConversationBot;
  @MockitoBean ResumeConversationBotUseCase resumeConversationBot;
  @MockitoBean ClearBotConversationsUseCase clearBotConversations;
  @MockitoBean com.expressai.application.port.in.ListBotConversationsUseCase listBotConversations;
  @MockitoBean UpdateConversationDisplayPhoneUseCase updateConversationDisplayPhone;
  @MockitoBean com.expressai.application.port.in.UpdateConversationMarketingOptOutUseCase updateConversationMarketingOptOut;
  @MockitoBean HideConversationUseCase hideConversation;
  @MockitoBean com.expressai.application.port.in.DismissSupervisionUseCase dismissSupervision;
  @MockitoBean com.expressai.application.port.in.ResetConversationContextUseCase resetConversationContext;
  @MockitoBean com.expressai.application.port.in.AssignReferralCodeUseCase assignReferralCode;
  @MockitoBean com.expressai.application.port.in.SendReferralKitUseCase sendReferralKit;
  @MockitoBean com.expressai.application.port.in.RecordCustomerPurchaseUseCase recordCustomerPurchase;
  @MockitoBean com.expressai.application.port.in.ReplaceCustomerMemoryUseCase replaceCustomerMemory;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @BeforeEach
  void authenticate() {
    AuthenticatedUser principal = new AuthenticatedUser(
        USER, "alice@example.com", "$h", true, List.of());
    SecurityContext ctx = SecurityContextHolder.createEmptyContext();
    ctx.setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    SecurityContextHolder.setContext(ctx);
  }

  @Test
  void listMessagesReturnsChronologicalMessages() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    WhatsappJid jid = WhatsappJid.of("5511999999999@s.whatsapp.net");
    Conversation conv = Conversation.start(ConversationId.of("c_1"), BotId.of("b_1"), jid, NOW);
    conv.appendUserMessage(MessageId.of("m_1"), "hello", NOW.plusSeconds(1));
    conv.appendAssistantMessage(MessageId.of("m_2"), "hi back", NOW.plusSeconds(2));
    when(conversationRepository.findBotId(ConversationId.of("c_1")))
        .thenReturn(Optional.of(BotId.of("b_1")));
    when(conversationRepository.findMessages(eq(ConversationId.of("c_1")), anyInt(), isNull()))
        .thenReturn(conv.messages());
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));

    mvc.perform(get("/api/conversations/c_1/messages"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].content").value("hello"))
        .andExpect(jsonPath("$[0].role").value("USER"))
        .andExpect(jsonPath("$[1].content").value("hi back"))
        .andExpect(jsonPath("$[1].role").value("ASSISTANT"))
        .andExpect(jsonPath("$[1].manualReply").value(false));
  }

  @Test
  void listMessagesReturns404WhenConversationMissing() throws Exception {
    when(conversationRepository.findBotId(ConversationId.of("missing")))
        .thenReturn(Optional.empty());

    mvc.perform(get("/api/conversations/missing/messages"))
        .andExpect(status().isNotFound());
  }

  @Test
  void listMessagesReturns403WhenBotNotOwned() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_other"), "Bot", "p", NOW);
    when(conversationRepository.findBotId(ConversationId.of("c_1")))
        .thenReturn(Optional.of(BotId.of("b_1")));
    when(botRepository.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));

    mvc.perform(get("/api/conversations/c_1/messages"))
        .andExpect(status().isForbidden());
  }

  @Test
  void dismissingTheNoteAndTheFlagReturnsTheClearedConversation() throws Exception {
    Conversation conv = Conversation.start(ConversationId.of("c_1"), BotId.of("b_1"),
        WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    when(dismissSupervision.clearNote(USER, ConversationId.of("c_1"))).thenReturn(conv);
    when(dismissSupervision.clearFlag(USER, ConversationId.of("c_2")))
        .thenThrow(new com.expressai.domain.exception.ConversationNotFoundException(
            ConversationId.of("c_2")));

    mvc.perform(delete("/api/conversations/c_1/supervisor-note").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.supervisorNote").value((Object) null))
        .andExpect(jsonPath("$.flagReason").value((Object) null));
    mvc.perform(delete("/api/conversations/c_2/flag").with(csrf()))
        .andExpect(status().isNotFound());
  }

  @Test
  void listBotConversationsReturnsThreads() throws Exception {
    Bot bot = Bot.create(BotId.of("b_1"), USER, "Bot", "p", NOW);
    Conversation conv = Conversation.start(
        ConversationId.of("c_1"),
        BotId.of("b_1"),
        WhatsappJid.of("5511999999999@s.whatsapp.net"),
        NOW);
    conv.appendUserMessage(MessageId.of("m_1"), "hello", NOW.plusSeconds(1));
    conv.updateContactName("Marta", NOW.plusSeconds(2));
    Conversation unlinkedOwner = Conversation.start(
        ConversationId.of("c_owner"),
        BotId.of("b_1"),
        WhatsappJid.of("5511888888888@s.whatsapp.net"),
        NOW);
    unlinkedOwner.markOwnerAdmin();
    // The owner's own question is a USER bubble and ownerLastReadAt was never stamped, so the
    // aggregate says "unread" — but an owner thread is never pending owner attention.
    unlinkedOwner.appendUserMessage(MessageId.of("m_o"), "métricas?", NOW.plusSeconds(2));
    unlinkedOwner.pauseBot(NOW.plusSeconds(3));
    when(listBotConversations.list(USER, BotId.of("b_1"))).thenReturn(List.of(
        new com.expressai.application.port.in.ListBotConversationsUseCase.Listed(conv, false),
        new com.expressai.application.port.in.ListBotConversationsUseCase.Listed(
            unlinkedOwner, true)));

    mvc.perform(get("/api/bots/b_1/conversations"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value("c_1"))
        .andExpect(jsonPath("$[0].whatsappJid").value("5511999999999@s.whatsapp.net"))
        .andExpect(jsonPath("$[0].lastMessageContent").value("hello"))
        .andExpect(jsonPath("$[0].lastMessageRole").value("USER"))
        .andExpect(jsonPath("$[0].contactName").value("Marta"))
        .andExpect(jsonPath("$[0].ownerThread").value(false))
        // Spec 2026-09-05 v2 §1: the unlinked owner thread rides the same list, flagged, with
        // its pause — so the paused badge and "Reanudar bot" render for it like any row.
        .andExpect(jsonPath("$[1].id").value("c_owner"))
        .andExpect(jsonPath("$[1].ownerThread").value(true))
        .andExpect(jsonPath("$[1].botPaused").value(true))
        .andExpect(jsonPath("$[1].unread").value(false));
  }

  @Test
  void updateMarketingOptOutReflectsFlag() throws Exception {
    Conversation conv = Conversation.start(
        ConversationId.of("c_1"), BotId.of("b_1"),
        WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    conv.optOutOfMarketing(NOW.plusSeconds(5));
    when(updateConversationMarketingOptOut.update(any())).thenReturn(conv);

    mvc.perform(patch("/api/conversations/c_1/marketing-opt-out").with(csrf())
            .contentType("application/json").content("{\"optOut\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.marketingOptOut").value(true));
  }

  @Test
  void pauseBotMarksConversationPaused() throws Exception {
    Conversation conv = Conversation.start(
        ConversationId.of("c_1"),
        BotId.of("b_1"),
        WhatsappJid.of("5511999999999@s.whatsapp.net"),
        NOW);
    conv.pauseBot(NOW.plusSeconds(5));
    when(pauseConversationBot.pause(any())).thenReturn(conv);

    mvc.perform(post("/api/conversations/c_1/pause").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("c_1"))
        .andExpect(jsonPath("$.botPaused").value(true))
        .andExpect(jsonPath("$.botPausedAt").exists());
  }

  @Test
  void resumeBotClearsPausedFlag() throws Exception {
    Conversation conv = Conversation.start(
        ConversationId.of("c_1"),
        BotId.of("b_1"),
        WhatsappJid.of("5511999999999@s.whatsapp.net"),
        NOW);
    when(resumeConversationBot.resume(any())).thenReturn(conv);

    mvc.perform(post("/api/conversations/c_1/resume").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("c_1"))
        .andExpect(jsonPath("$.botPaused").value(false));
  }

  @Test
  void sendMessagePostsManualReplyAndReturnsCreatedMessage() throws Exception {
    Message sent = Message.of(
        MessageId.of("m_3"),
        ConversationId.of("c_1"),
        MessageRole.ASSISTANT,
        "manual reply",
        NOW.plusSeconds(5),
        true);
    when(sendConversationReply.send(any())).thenReturn(sent);

    mvc.perform(post("/api/conversations/c_1/messages")
            .with(csrf())
            .contentType("application/json")
            .content("{\"content\":\"manual reply\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content").value("manual reply"))
        .andExpect(jsonPath("$.manualReply").value(true));
  }

  @Test
  void resetContextClearsTheAiMemoryForThatConversation() throws Exception {
    mvc.perform(post("/api/conversations/c_1/reset-context").with(csrf()))
        .andExpect(status().isNoContent());

    verify(resetConversationContext).reset(
        new com.expressai.application.port.in.ResetConversationContextUseCase.Command(
            USER, ConversationId.of("c_1")));
  }

  @Test
  void deleteConversationHidesItAndReturnsNoContent() throws Exception {
    mvc.perform(delete("/api/conversations/c_1").with(csrf()))
        .andExpect(status().isNoContent());

    verify(hideConversation).hide(
        new HideConversationUseCase.Command(USER, ConversationId.of("c_1")));
  }

  @Test
  void putMemoryReplacesTheCustomerMemoryAndEchoesIt() throws Exception {
    Conversation conv = Conversation.start(
        ConversationId.of("c_1"), BotId.of("b_1"),
        WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    conv.rememberFact("delivery address", "Calle Alicante 18", NOW.plusSeconds(5));
    when(replaceCustomerMemory.replace(any())).thenReturn(conv);

    mvc.perform(put("/api/conversations/c_1/memory").with(csrf())
            .contentType("application/json")
            .content("{\"facts\":[{\"key\":\"delivery address\",\"value\":\"Calle Alicante 18\"}]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.customerMemory[0].key").value("delivery address"))
        .andExpect(jsonPath("$.customerMemory[0].value").value("Calle Alicante 18"))
        .andExpect(jsonPath("$.customerMemory[0].updatedAt").value("2026-04-29T10:00:05Z"));

    verify(replaceCustomerMemory).replace(
        new com.expressai.application.port.in.ReplaceCustomerMemoryUseCase.Command(
            USER, ConversationId.of("c_1"),
            List.of(new com.expressai.application.port.in.ReplaceCustomerMemoryUseCase.Entry(
                "delivery address", "Calle Alicante 18"))));
  }

  @Test
  void putMemoryRejectsATwentyFirstFactWith400() throws Exception {
    StringBuilder body = new StringBuilder("{\"facts\":[");
    for (int i = 0; i <= 20; i++) {
      if (i > 0) body.append(',');
      body.append("{\"key\":\"k").append(i).append("\",\"value\":\"v\"}");
    }
    body.append("]}");

    mvc.perform(put("/api/conversations/c_1/memory").with(csrf())
            .contentType("application/json").content(body.toString()))
        .andExpect(status().isBadRequest());
  }

  @Test
  void putMemoryRejectsAnOverlongValueWith400() throws Exception {
    // @Size on MemoryFactRequest.value was dropped (it counts UTF-16 units, not code points), so
    // this now reaches the (mocked) use case, which is where the code-point-correct cap is
    // enforced. This proves the IllegalArgumentException -> 400 mapping for this endpoint.
    when(replaceCustomerMemory.replace(any()))
        .thenThrow(new IllegalArgumentException("fact value must be 200 characters or fewer"));

    mvc.perform(put("/api/conversations/c_1/memory").with(csrf())
            .contentType("application/json")
            .content("{\"facts\":[{\"key\":\"notes\",\"value\":\"" + "x".repeat(201) + "\"}]}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void putMemoryAcceptsAValueOf150EmojiCodePoints() throws Exception {
    // 150 code points = 300 UTF-16 units — within CustomerMemory.MAX_VALUE_LENGTH (200 code
    // points) but would have been rejected by a UTF-16-counting @Size(max = 200).
    String value = "😀".repeat(150);
    Conversation conv = Conversation.start(
        ConversationId.of("c_1"), BotId.of("b_1"),
        WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    when(replaceCustomerMemory.replace(any())).thenReturn(conv);

    mvc.perform(put("/api/conversations/c_1/memory").with(csrf())
            .contentType("application/json")
            .content("{\"facts\":[{\"key\":\"notes\",\"value\":\"" + value + "\"}]}"))
        .andExpect(status().isOk());
  }

  @Test
  void conversationResponseCarriesAnEmptyMemoryListByDefault() throws Exception {
    Conversation conv = Conversation.start(
        ConversationId.of("c_1"), BotId.of("b_1"),
        WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    conv.optOutOfMarketing(NOW.plusSeconds(5));
    when(updateConversationMarketingOptOut.update(any())).thenReturn(conv);

    mvc.perform(patch("/api/conversations/c_1/marketing-opt-out").with(csrf())
            .contentType("application/json").content("{\"optOut\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.customerMemory").isArray())
        .andExpect(jsonPath("$.customerMemory.length()").value(0));
  }
}
