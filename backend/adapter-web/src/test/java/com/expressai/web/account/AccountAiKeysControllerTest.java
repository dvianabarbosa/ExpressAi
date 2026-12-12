package com.expressai.web.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.ManageAiKeysUseCase;
import com.expressai.application.port.in.ManageAiKeysUseCase.AiKeyView;
import com.expressai.application.spend.AiKeyRejectedException;
import com.expressai.application.spend.AiKeyTestUnavailableException;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.id.UserId;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.time.Instant;
import java.util.List;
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

@WebMvcTest(controllers = AccountAiKeysController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class AccountAiKeysControllerTest {

  private static final UserId USER = UserId.of("u_alice");
  private static final String SECRET = "sk-ant-super-secret-key-1234";

  @Autowired MockMvc mvc;

  @MockitoBean ManageAiKeysUseCase keys;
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
  void listShowsStatusAndLastFourOnly() throws Exception {
    when(keys.list(USER)).thenReturn(List.of(
        new AiKeyView(AiProvider.ANTHROPIC, "ACTIVE", "1234", null, Instant.parse("2026-12-01T00:00:00Z")),
        new AiKeyView(AiProvider.OPENAI, "FAILING", "9876", AiKeyFailureReason.NO_CREDIT, null),
        new AiKeyView(AiProvider.GEMINI, "NONE", null, null, null)));

    String body = mvc.perform(get("/api/account/ai-keys"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].provider").value("ANTHROPIC"))
        .andExpect(jsonPath("$[0].status").value("ACTIVE"))
        .andExpect(jsonPath("$[0].last4").value("1234"))
        .andExpect(jsonPath("$[1].failingReason").value("NO_CREDIT"))
        .andExpect(jsonPath("$[2].status").value("NONE"))
        .andReturn().getResponse().getContentAsString();

    assertThat(body).doesNotContain("apiKey").doesNotContain("keyCipher");
  }

  @Test
  void aKeyThatPassesTheTestIsSavedAndTheResponseCarriesNoKey() throws Exception {
    when(keys.save(USER, AiProvider.ANTHROPIC, SECRET)).thenReturn(
        new AiKeyView(AiProvider.ANTHROPIC, "ACTIVE", "1234", null, Instant.parse("2026-12-11T10:00:00Z")));

    String body = mvc.perform(put("/api/account/ai-keys/anthropic").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":\"" + SECRET + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ACTIVE"))
        .andExpect(jsonPath("$.last4").value("1234"))
        .andReturn().getResponse().getContentAsString();

    assertThat(body).doesNotContain(SECRET).doesNotContain("apiKey");
  }

  @Test
  void aRejectedKeyIs400AndTheMessageDoesNotEchoIt() throws Exception {
    when(keys.save(any(), any(), any())).thenThrow(
        new AiKeyRejectedException(AiProvider.ANTHROPIC, AiKeyFailureReason.INVALID_KEY));

    String body = mvc.perform(put("/api/account/ai-keys/ANTHROPIC").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":\"" + SECRET + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("ai_key_rejected"))
        .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Anthropic")))
        .andReturn().getResponse().getContentAsString();

    assertThat(body).doesNotContain(SECRET);
  }

  @Test
  void anUnreachableProviderIs503() throws Exception {
    when(keys.save(any(), any(), any())).thenThrow(new AiKeyTestUnavailableException(AiProvider.GEMINI));

    mvc.perform(put("/api/account/ai-keys/gemini").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":\"" + SECRET + "\"}"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.error").value("ai_key_unreachable"));
  }

  @Test
  void aBlankKeyIs400AndAnUnknownProviderIs400() throws Exception {
    mvc.perform(put("/api/account/ai-keys/openai").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":\"  \"}"))
        .andExpect(status().isBadRequest());
    mvc.perform(put("/api/account/ai-keys/mistral").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":\"" + SECRET + "\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void removeIs204() throws Exception {
    mvc.perform(delete("/api/account/ai-keys/openai").with(csrf()))
        .andExpect(status().isNoContent());

    verify(keys).remove(eq(USER), eq(AiProvider.OPENAI));
  }
}
