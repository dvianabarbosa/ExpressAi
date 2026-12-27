package com.expressai.web.bot;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.AssistantProposalUseCase;
import com.expressai.application.port.in.InstructionVersionsUseCase;
import com.expressai.application.port.in.KnowledgeEntryUseCase;
import com.expressai.domain.entity.InstructionVersion;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.BotKnowledgeEntry;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.AssistantNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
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
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {AssistantProposalController.class, KnowledgeEntryController.class,
    InstructionVersionsController.class})
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class AssistantControllersTest {

  private static final UserId USER = UserId.of("u_alice");
  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

  @Autowired MockMvc mvc;
  @MockitoBean AssistantProposalUseCase proposals;
  @MockitoBean InstructionVersionsUseCase history;
  @MockitoBean KnowledgeEntryUseCase entries;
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
  void approvePassesTheEditedTextAndReturnsTheState() throws Exception {
    AssistantProposal done = new AssistantProposal("p_1", BotId.of("b_1"),
        ConversationId.of("c_1"), AssistantProposal.Kind.ADD_KNOWLEDGE_ENTRY, Map.of(), "s",
        AssistantProposal.Status.EXECUTED, NOW, NOW, NOW);
    when(proposals.approve(USER, BotId.of("b_1"), "p_1", "edited")).thenReturn(done);

    mvc.perform(post("/api/bots/b_1/proposals/p_1/approve").with(csrf())
            .contentType("application/json").content("{\"text\":\"edited\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("EXECUTED"));
  }

  @Test
  void unknownProposalIs404AndADecidedOneIs409() throws Exception {
    when(proposals.approve(any(), any(), any(), any()))
        .thenThrow(new AssistantNotFoundException("proposal not found"));
    mvc.perform(post("/api/bots/b_1/proposals/x/approve").with(csrf()))
        .andExpect(status().isNotFound());

    when(proposals.decline(any(), any(), any()))
        .thenThrow(new AssistantConflictException("proposal_decided", "already"));
    mvc.perform(post("/api/bots/b_1/proposals/p_1/decline").with(csrf()))
        .andExpect(status().isConflict());
  }

  @Test
  void knowledgeEntriesCreateAndRejectAnOverlongBody() throws Exception {
    when(entries.create(USER, BotId.of("b_1"), "Parking", "Free")).thenReturn(
        new BotKnowledgeEntry("k_1", BotId.of("b_1"), "Parking", "Free",
            BotKnowledgeEntry.Source.OWNER, NOW, NOW));
    mvc.perform(post("/api/bots/b_1/knowledge-entries").with(csrf())
            .contentType("application/json")
            .content("{\"title\":\"Parking\",\"body\":\"Free\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value("k_1"));

    when(entries.create(USER, BotId.of("b_1"), "Parking", "long"))
        .thenThrow(new IllegalArgumentException("body must be 2000 characters or fewer"));
    mvc.perform(post("/api/bots/b_1/knowledge-entries").with(csrf())
            .contentType("application/json")
            .content("{\"title\":\"Parking\",\"body\":\"long\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void instructionHistoryAndRestore() throws Exception {
    BotId bot = BotId.of("b_1");
    String path = "/api/bots/b_1/instruction-versions";
    when(history.list(USER, bot)).thenReturn(new InstructionVersionsUseCase.History(false,
        List.of(new InstructionVersion("v", bot, "old", InstructionVersion.Source.MANAGER, NOW))));
    mvc.perform(get(path)).andExpect(status().isOk())
        .andExpect(jsonPath("$.locked").value(false))
        .andExpect(jsonPath("$.versions[0].id").value("v"))
        .andExpect(jsonPath("$.versions[0].source").value("MANAGER"))
        .andExpect(jsonPath("$.versions[0].body").value("old"))
        .andExpect(jsonPath("$.versions[0].createdAt").exists())
        .andExpect(jsonPath("$.versions[0].botId").doesNotExist());
    when(history.restore(USER, bot, "v")).thenReturn("old")
        .thenThrow(new AssistantConflictException("instructions_locked", "fixed"));
    mvc.perform(post(path + "/v/restore").with(csrf())).andExpect(status().isOk())
        .andExpect(jsonPath("$.personality").value("old"));
    mvc.perform(post(path + "/v/restore").with(csrf())).andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("instructions_locked"));
    when(history.restore(USER, bot, "other")).thenThrow(new AssistantNotFoundException("missing"));
    mvc.perform(post(path + "/other/restore").with(csrf())).andExpect(status().isNotFound());
  }

  @Test
  void anotherAccountsHistoryIsHidden() throws Exception {
    BotId bot = BotId.of("b_other");
    when(history.list(USER, bot)).thenThrow(new BotNotFoundException(bot));
    when(history.restore(USER, bot, "v")).thenThrow(new BotNotFoundException(bot));
    String path = "/api/bots/b_other/instruction-versions";
    mvc.perform(get(path)).andExpect(status().isNotFound());
    mvc.perform(post(path + "/v/restore").with(csrf())).andExpect(status().isNotFound());
  }
}
