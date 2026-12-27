package com.expressai.web.bot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.TestChatUseCase;
import com.expressai.application.port.in.TestChatUseCase.Role;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

@WebMvcTest(controllers = BotTestChatController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class BotTestChatControllerTest {

  private static final UserId USER = UserId.of("u_alice");

  @Autowired MockMvc mvc;

  @MockitoBean TestChatUseCase testChat;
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

  private static final String BODY =
      "{\"history\":[{\"role\":\"customer\",\"text\":\"Hola\"},"
          + "{\"role\":\"assistant\",\"text\":\"¡Hola!\"}],\"message\":\"¿Horario?\"}";

  @Test
  void aReplyIs200AndTheTranscriptIsForwarded() throws Exception {
    ArgumentCaptor<TestChatUseCase.Command> cap =
        ArgumentCaptor.forClass(TestChatUseCase.Command.class);
    when(testChat.reply(cap.capture())).thenReturn(new TestChatUseCase.Replied("De 9 a 20."));

    mvc.perform(post("/api/bots/b_1/test-chat").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(BODY))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.reply").value("De 9 a 20."));

    TestChatUseCase.Command sent = cap.getValue();
    assertThat(sent.ownerId()).isEqualTo(USER);
    assertThat(sent.botId()).isEqualTo(BotId.of("b_1"));
    assertThat(sent.message()).isEqualTo("¿Horario?");
    assertThat(sent.history()).extracting(TestChatUseCase.Turn::role)
        .containsExactly(Role.CUSTOMER, Role.ASSISTANT);
  }

  @Test
  void aBotTheUserDoesNotOwnIs404() throws Exception {
    when(testChat.reply(any())).thenThrow(new BotNotFoundException(BotId.of("b_1")));

    mvc.perform(post("/api/bots/b_1/test-chat").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(BODY))
        .andExpect(status().isNotFound());
  }

  @Test
  void anInvalidMessageIs400() throws Exception {
    when(testChat.reply(any())).thenThrow(
        new IllegalArgumentException("message must be at most 2000 characters"));

    mvc.perform(post("/api/bots/b_1/test-chat").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(BODY))
        .andExpect(status().isBadRequest());
  }

  @Test
  void anUnknownHistoryRoleIs400WithoutCallingTheUseCase() throws Exception {
    mvc.perform(post("/api/bots/b_1/test-chat").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"history\":[{\"role\":\"system\",\"text\":\"x\"}],\"message\":\"hi\"}"))
        .andExpect(status().isBadRequest());
    verify(testChat, never()).reply(any());
  }

  @Test
  void theRateLimitIs429WithRetryAfter() throws Exception {
    when(testChat.reply(any())).thenReturn(new TestChatUseCase.RateLimited(42));

    mvc.perform(post("/api/bots/b_1/test-chat").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(BODY))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string("Retry-After", "42"))
        .andExpect(jsonPath("$.error").value("rate_limited"))
        .andExpect(jsonPath("$.retryAfterSeconds").value(42));
  }

  @Test
  void theSpendCapIs402() throws Exception {
    when(testChat.reply(any())).thenReturn(new TestChatUseCase.SpendCapReached());

    mvc.perform(post("/api/bots/b_1/test-chat").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(BODY))
        .andExpect(status().isPaymentRequired())
        .andExpect(jsonPath("$.error").value("spend_cap_reached"));
  }

  @Test
  void aFailedModelCallIs502() throws Exception {
    when(testChat.reply(any())).thenReturn(new TestChatUseCase.Unavailable());

    mvc.perform(post("/api/bots/b_1/test-chat").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(BODY))
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.error").value("model_unavailable"));
  }

  @Test
  void forwardsOnlyTheProposalIdAndReturnsConflictCodes() throws Exception {
    var command = new TestChatUseCase.Command(USER, BotId.of("b_1"), List.of(), "hi", "p");
    when(testChat.reply(command)).thenReturn(new TestChatUseCase.Replied("example"))
        .thenThrow(new com.expressai.domain.exception.AssistantConflictException("proposal_decided", "done"))
        .thenThrow(new com.expressai.domain.exception.AssistantConflictException("proposal_expired", "old"))
        .thenThrow(new com.expressai.domain.exception.AssistantNotFoundException("missing"));
    String path = "/api/bots/b_1/test-chat";
    String body = "{\"message\":\"hi\",\"proposalId\":\"p\"}";
    mvc.perform(post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isOk()).andExpect(jsonPath("$.reply").value("example"));
    for (String code : List.of("proposal_decided", "proposal_expired")) {
      mvc.perform(post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
          .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value(code));
    }
    mvc.perform(post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isNotFound());
  }
}
