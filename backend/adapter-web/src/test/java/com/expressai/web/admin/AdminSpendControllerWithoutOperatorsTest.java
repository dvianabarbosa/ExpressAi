package com.expressai.web.admin;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.GetSpendReportUseCase;
import com.expressai.domain.id.UserId;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.util.List;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** No {@code expressai.admin.emails} configured (the default): nobody is an operator. */
@WebMvcTest(controllers = AdminSpendController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class AdminSpendControllerWithoutOperatorsTest {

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
  void everyoneIsForbiddenWhenNoOperatorIsConfigured() throws Exception {
    signIn("owner@shop.test");
    mvc.perform(get("/api/admin/spend")).andExpect(status().isForbidden());
    verifyNoInteractions(reports);
  }

  @Test
  void anEmptyEmailIsNotAnOperator() throws Exception {
    signIn("");
    mvc.perform(get("/api/admin/spend")).andExpect(status().isForbidden());
    verifyNoInteractions(reports);
  }
}
