package com.expressai.web.broadcast;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.DeleteBroadcastUseCase;
import com.expressai.application.port.in.GetBroadcastReportUseCase;
import com.expressai.application.port.in.SendAnnouncementUseCase;
import com.expressai.domain.id.BroadcastId;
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

@WebMvcTest(controllers = BroadcastController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class BroadcastControllerTest {

  private static final UserId USER = UserId.of("u_alice");
  private static final Instant NOW = Instant.parse("2026-06-03T08:00:00Z");

  @Autowired MockMvc mvc;

  @MockitoBean SendAnnouncementUseCase sendAnnouncement;
  @MockitoBean GetBroadcastReportUseCase reports;
  @MockitoBean DeleteBroadcastUseCase deleteBroadcast;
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
  void sendReturnsResult() throws Exception {
    when(sendAnnouncement.run(any())).thenReturn(
        new SendAnnouncementUseCase.Result(BroadcastId.of("bc_1"), 3, 2));

    mvc.perform(post("/api/bots/b_1/announcements").with(csrf())
            .contentType("application/json")
            .content("{\"templateName\":\"promo\",\"language\":\"es\",\"bodyParams\":[\"Ana\"],"
                + "\"recipientConversationIds\":[\"c_1\",\"c_2\",\"c_3\"]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.broadcastId").value("bc_1"))
        .andExpect(jsonPath("$.totalRecipients").value(3))
        .andExpect(jsonPath("$.sent").value(2));
  }

  @Test
  void sendRejectsEmptyRecipients() throws Exception {
    mvc.perform(post("/api/bots/b_1/announcements").with(csrf())
            .contentType("application/json")
            .content("{\"templateName\":\"promo\",\"language\":\"es\",\"recipientConversationIds\":[]}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void reportReturnsPerRecipientRows() throws Exception {
    when(reports.report(any(), any(), any())).thenReturn(
        new GetBroadcastReportUseCase.Report(
            "bc_1", "promo", "es", NOW, 2, 0, 1, 1, 0,
            List.of(
                new GetBroadcastReportUseCase.RecipientRow("c_1", "Ana", "READ", null),
                new GetBroadcastReportUseCase.RecipientRow("c_2", "Bob", "DELIVERED", null))));

    mvc.perform(get("/api/bots/b_1/announcements/bc_1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.read").value(1))
        .andExpect(jsonPath("$.recipients[0].label").value("Ana"))
        .andExpect(jsonPath("$.recipients[0].status").value("READ"));
  }
}
