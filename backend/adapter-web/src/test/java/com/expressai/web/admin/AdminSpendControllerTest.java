package com.expressai.web.admin;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.GetSpendReportUseCase;
import com.expressai.application.port.in.GetSpendReportUseCase.AccountSpend;
import com.expressai.application.port.in.GetSpendReportUseCase.Amounts;
import com.expressai.application.port.in.GetSpendReportUseCase.SpendReport;
import com.expressai.domain.id.UserId;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AdminSpendController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
@TestPropertySource(properties = "expressai.admin.emails=ops@expressai.test")
class AdminSpendControllerTest {

  @Autowired MockMvc mvc;

  @MockitoBean GetSpendReportUseCase reports;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @AfterEach
  void clear() {
    SecurityContextHolder.clearContext();
  }

  private static void signIn(String email) {
    AuthenticatedUser principal =
        new AuthenticatedUser(UserId.of("u_me"), email, "$h", true, List.of());
    SecurityContext ctx = SecurityContextHolder.createEmptyContext();
    ctx.setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    SecurityContextHolder.setContext(ctx);
  }

  @Test
  void operatorGetsTheReportInUsd() throws Exception {
    signIn("OPS@expressai.test");
    when(reports.report()).thenReturn(new SpendReport(Instant.parse("2026-09-25T10:00:00Z"),
        new Amounts(1_234_567, 2_000_000, 3_000_000, 2_500_000), Amounts.ZERO,
        List.of(new AccountSpend("u1", "a@x.test", "FREE", List.of("Shop"),
            new Amounts(10_000, 20_000, 2_990_000, 2_000_000),
            Map.of("CHAT", 990_000L, "VOICE_CALL", 2_000_000L), 800, Amounts.ZERO,
            new Amounts(0, 0, 4_560_000, 1_000_000))),
        Amounts.ZERO, new Amounts(0, 0, 4_560_000, 1_000_000)));

    mvc.perform(get("/api/admin/spend"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.platform.today").value(1.23))
        .andExpect(jsonPath("$.accounts[0].email").value("a@x.test"))
        .andExpect(jsonPath("$.accounts[0].total.last30").value(2.99))
        .andExpect(jsonPath("$.accounts[0].byFeature30d.VOICE_CALL").value(2.0))
        .andExpect(jsonPath("$.accounts[0].voiceMinutes30d").value(13))
        .andExpect(jsonPath("$.accounts[0].estimated.last30").value(0.0))
        .andExpect(jsonPath("$.accounts[0].ownerPaid.last30").value(4.56))
        .andExpect(jsonPath("$.ownerPaid.monthToDate").value(1.0));
  }

  @Test
  void anyoneElseIsForbidden() throws Exception {
    signIn("owner@shop.test");
    mvc.perform(get("/api/admin/spend")).andExpect(status().isForbidden());
  }
}
