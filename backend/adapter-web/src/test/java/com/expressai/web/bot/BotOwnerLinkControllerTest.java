package com.expressai.web.bot;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.BotAdminLinkUseCase;
import com.expressai.application.port.in.BotAdminLinkUseCase.LinkStatus;
import com.expressai.application.port.in.BotAdminLinkUseCase.MintedCode;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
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
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = BotOwnerLinkController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class BotOwnerLinkControllerTest {

  private static final UserId USER = UserId.of("u_alice");
  private static final BotId BOT = BotId.of("b_1");

  @Autowired MockMvc mvc;

  @MockitoBean BotAdminLinkUseCase adminLink;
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
  void mintReturnsCodeAndExpiry() throws Exception {
    when(adminLink.mint(USER, BOT)).thenReturn(new MintedCode(
        "123456", Instant.parse("2026-08-31T10:10:00Z")));

    mvc.perform(post("/api/bots/b_1/owner-link/code").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("123456"));
  }

  @Test
  void unavailablePlatformMailIsAConflictWithThePrerequisiteCode() throws Exception {
    when(adminLink.mint(USER, BOT)).thenThrow(new com.expressai.domain.exception.AssistantConflictException(
        "confirmation_email_unavailable", "The operator must enable platform email first."));
    mvc.perform(post("/api/bots/b_1/owner-link/code").with(csrf()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("confirmation_email_unavailable"));
  }

  @Test
  void statusReportsLinkAndEmailPrerequisites() throws Exception {
    when(adminLink.status(USER, BOT)).thenReturn(new LinkStatus(
        true, "••••••••222", Instant.parse("2026-08-30T09:00:00Z"), true, false, true));

    mvc.perform(get("/api/bots/b_1/owner-link"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.linked").value(true))
        .andExpect(jsonPath("$.maskedPhone").value("••••••••222"))
        .andExpect(jsonPath("$.whatsappConnected").value(true))
        .andExpect(jsonPath("$.relayOnly").value(false))
        .andExpect(jsonPath("$.confirmationEmailAvailable").value(true));
  }

  @Test
  void unlinkReturnsNoContent() throws Exception {
    mvc.perform(delete("/api/bots/b_1/owner-link").with(csrf()))
        .andExpect(status().isNoContent());
    verify(adminLink).unlink(USER, BOT);
  }

  @Test
  void resetContextReturnsNoContent() throws Exception {
    mvc.perform(post("/api/bots/b_1/owner-link/reset-context").with(csrf()))
        .andExpect(status().isNoContent());
    verify(adminLink).resetContext(USER, BOT);
  }

  @Test
  void foreignBotIs403ThroughTheOwnershipException() throws Exception {
    when(adminLink.status(any(), any()))
        .thenThrow(new BotOwnershipException(BOT, UserId.of("u_bob"), USER));

    mvc.perform(get("/api/bots/b_1/owner-link")).andExpect(status().isForbidden());
  }
}
