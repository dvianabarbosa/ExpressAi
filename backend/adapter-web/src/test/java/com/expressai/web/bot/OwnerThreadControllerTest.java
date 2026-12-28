package com.expressai.web.bot;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.OwnerThreadUseCase;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ActionCard;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = OwnerThreadController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class OwnerThreadControllerTest {

  private static final UserId USER = UserId.of("u_alice");
  private static final BotId BOT = BotId.of("b_1");

  @Autowired MockMvc mvc;

  @MockitoBean OwnerThreadUseCase ownerThread;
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
  void anotherOwnersAssistantIs404() throws Exception {
    when(ownerThread.view(USER, BOT, null)).thenThrow(new BotNotFoundException(BOT));

    mvc.perform(get("/api/bots/b_1/owner-thread")).andExpect(status().isNotFound());
  }

  @Test
  void theViewCarriesMessagesWorkingAndUnread() throws Exception {
    Message message = Message.of(MessageId.of("m1"), ConversationId.of("c1"), MessageRole.USER,
        "hi", Instant.parse("2026-12-08T10:00:00Z"));
    when(ownerThread.view(USER, BOT, "m0")).thenReturn(new OwnerThreadUseCase.View(
        "c1", List.of(message), List.of(), 2, true, true, false));

    mvc.perform(get("/api/bots/b_1/owner-thread").param("after", "m0"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.messages[0].role").value("owner"))
        .andExpect(jsonPath("$.unread").value(2))
        .andExpect(jsonPath("$.working").value(true))
        .andExpect(jsonPath("$.urgentEmail").value(false));
  }

  @Test
  void eachMessageCarriesItsConnectCardOrNull() throws Exception {
    Instant at = Instant.parse("2026-12-08T10:00:00Z");
    Message plain = Message.of(MessageId.of("m1"), ConversationId.of("c1"), MessageRole.ASSISTANT,
        "hi", at);
    Message card = Message.of(MessageId.of("m2"), ConversationId.of("c1"), MessageRole.ASSISTANT,
        "connect", at.plusSeconds(1)).withActionCard(ActionCard.CONNECT_WHATSAPP);
    when(ownerThread.view(USER, BOT, null)).thenReturn(new OwnerThreadUseCase.View(
        "c1", List.of(plain, card), List.of(), 0, false, true, true));

    mvc.perform(get("/api/bots/b_1/owner-thread"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.messages[0].actionCard").doesNotExist())
        .andExpect(jsonPath("$.messages[1].actionCard").value("CONNECT_WHATSAPP"));
  }

  @Test
  void aMessageIs202() throws Exception {
    when(ownerThread.send(eq(USER), eq(BOT), eq("how many?"))).thenReturn(Message.of(
        MessageId.of("m1"), ConversationId.of("c1"), MessageRole.USER, "how many?",
        Instant.parse("2026-12-08T10:00:00Z")));

    mvc.perform(post("/api/bots/b_1/owner-thread/messages").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"how many?\"}"))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.id").value("m1"));
  }

  @Test
  void blankOrOverLongTextIs400() throws Exception {
    when(ownerThread.send(any(), any(), any()))
        .thenThrow(new IllegalArgumentException("message must not be blank"));

    mvc.perform(post("/api/bots/b_1/owner-thread/messages").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\" \"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void resetAndReadAre204() throws Exception {
    mvc.perform(post("/api/bots/b_1/owner-thread/reset").with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(post("/api/bots/b_1/owner-thread/read").with(csrf()))
        .andExpect(status().isNoContent());

    verify(ownerThread).reset(USER, BOT);
    verify(ownerThread).markRead(USER, BOT);
  }

  @Test
  void resetOfAnotherOwnersAssistantIs404() throws Exception {
    doThrow(new BotNotFoundException(BOT)).when(ownerThread).reset(USER, BOT);

    mvc.perform(post("/api/bots/b_1/owner-thread/reset").with(csrf()))
        .andExpect(status().isNotFound());
  }

  @Test
  void proposalCardsExposeStructuredPayloadsIncludingEmptyPassages() throws Exception {
    Instant now = Instant.parse("2026-12-26T10:00:00Z");
    var thread = ConversationId.of("c");
    var changes = List.of(Map.of("before", "", "after", "added"));
    var edit = AssistantProposal.pending("p1", BOT, thread, AssistantProposal.Kind.EDIT_INSTRUCTIONS,
        Map.of("changes", changes, "result", "new", "baseHash", "hash"), "edit", now);
    var restore = AssistantProposal.pending("p2", BOT, thread, AssistantProposal.Kind.RESTORE_INSTRUCTIONS,
        Map.of("changes", changes, "result", "prior", "baseHash", "hash", "versionId", "v"), "undo", now);
    var settings = AssistantProposal.pending("p3", BOT, thread, AssistantProposal.Kind.CHANGE_SETTINGS,
        Map.of("values", Map.of("city", "Madrid"), "changes",
            List.of(Map.of("field", "city", "before", "Paris", "after", "Madrid"))), "move", now);
    var action = AssistantProposal.pending("p4", BOT, thread, AssistantProposal.Kind.DASHBOARD_ACTION,
        Map.of("args", Map.of("text", "payload"), "line", "generation"), "exact summary", now);
    when(ownerThread.view(USER, BOT, null)).thenReturn(new OwnerThreadUseCase.View(
        "c", List.of(), List.of(edit, restore, settings, action), 0, false, true, true));
    mvc.perform(get("/api/bots/b_1/owner-thread")).andExpect(status().isOk())
        .andExpect(jsonPath("$.proposals[0].kind").value("EDIT_INSTRUCTIONS"))
        .andExpect(jsonPath("$.proposals[0].payload.changes[0].before").value(""))
        .andExpect(jsonPath("$.proposals[0].payload.result").doesNotExist())
        .andExpect(jsonPath("$.proposals[0].payload.baseHash").doesNotExist())
        .andExpect(jsonPath("$.proposals[1].payload.versionId").value("v"))
        .andExpect(jsonPath("$.proposals[2].payload.values.city").value("Madrid"))
        .andExpect(jsonPath("$.proposals[2].payload.changes[0].field").value("city"))
        .andExpect(jsonPath("$.proposals[3].summary").value("exact summary"))
        .andExpect(jsonPath("$.proposals[3].payload").isEmpty());
  }
}
