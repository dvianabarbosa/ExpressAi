package com.expressai.web.account;

import static org.assertj.core.api.Assertions.assertThat;



import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.GetAccountBillingUseCase;
import com.expressai.application.port.in.GetAccountBillingUseCase.Billing;
import com.expressai.application.port.in.GetAccountBillingUseCase.Spend;
import com.expressai.application.port.in.OpenBillingPortalUseCase;
import com.expressai.application.port.in.StartSubscriptionCheckoutUseCase;
import com.expressai.domain.enums.AiProvider;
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
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AccountBillingController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class AccountBillingControllerTest {

  private static final UserId USER = UserId.of("u_alice");

  @Autowired MockMvc mvc;

  @MockitoBean GetAccountBillingUseCase billing;
  @MockitoBean StartSubscriptionCheckoutUseCase startCheckout;
  @MockitoBean OpenBillingPortalUseCase openPortal;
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
  void spendCarriesPlatformSpendOwnKeysAndTheNoticeAndKeepsTheOldSpentField() throws Exception {
    Instant grace = Instant.parse("2027-01-10T00:00:00Z");
    when(billing.forUser(USER)).thenReturn(new Billing("PRO", "2026-12", 10, 5000, 1, 3, List.of(),
        new Spend(1_500_000, 2_000_000L, 75, false, Instant.parse("2027-01-01T00:00:00Z"),
            1_500_000, List.of(AiProvider.ANTHROPIC), List.of(AiProvider.OPENAI), grace)));

    String body = mvc.perform(get("/api/account/billing"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.spend.spentMicros").value(1_500_000))
        .andExpect(jsonPath("$.spend.platformSpentMicros").value(1_500_000))
        .andExpect(jsonPath("$.spend.ownKeys[0]").value("ANTHROPIC"))
        .andExpect(jsonPath("$.spend.failingKeys[0]").value("OPENAI"))
        .andExpect(jsonPath("$.spend.graceUntil").exists())
        .andReturn().getResponse().getContentAsString();

    assertThat(body).doesNotContain("apiKey");
  }
}
