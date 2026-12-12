package com.expressai.web.bot;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.ConfigureAutomationUseCase;
import com.expressai.application.port.in.ListAutomationRequestsUseCase;
import com.expressai.application.port.in.ListBotAutomationsUseCase;
import com.expressai.application.port.in.RequestAutomationUseCase;
import com.expressai.domain.entity.AutomationRequest;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.id.BotId;
import com.expressai.application.port.in.ListBotAutomationsUseCase.BotAutomationView;
import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.automation.ConfigField;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import com.expressai.web.error.RestExceptionHandler;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

@WebMvcTest(controllers = BotAutomationController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class BotAutomationControllerTest {

  private static final UserId USER = UserId.of("u_alice");

  @Autowired MockMvc mvc;

  @MockitoBean ListBotAutomationsUseCase listBotAutomations;
  @MockitoBean ConfigureAutomationUseCase configureAutomation;
  @MockitoBean RequestAutomationUseCase requestAutomation;
  @MockitoBean ListAutomationRequestsUseCase listAutomationRequests;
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

  private static BotAutomationView reminderView() {
    return new BotAutomationView(
        new AutomationDefinition(
            "daily-reminder", "Reminders", "desc",
            AutomationCategory.ENGAGEMENT, BotCategory.GENERAL, Optional.empty(),
            AutomationAvailability.CATALOG, AutomationTrigger.SCHEDULED),
        false,
        Map.of());
  }

  private static BotAutomationView orderCutoffView(boolean enabled, Integer hour) {
    Map<String, Object> config = new LinkedHashMap<>();
    config.put("enabled", enabled);
    config.put("hour", hour);
    return new BotAutomationView(
        new AutomationDefinition(
            "order-cutoff", "Same-day order cutoff", "desc",
            AutomationCategory.OPERATIONS, BotCategory.FOOD, Optional.of("FOOD_ORDERING"),
            AutomationAvailability.CATALOG, AutomationTrigger.SCHEDULED,
            List.of(
                ConfigField.bool("enabled", "Enabled"),
                ConfigField.integer("hour", "Cutoff hour", 0, 23))),
        enabled,
        config);
  }

  @Test
  void listsAutomationsWithSchemaAndValues() throws Exception {
    when(listBotAutomations.list(any()))
        .thenReturn(List.of(reminderView(), orderCutoffView(true, 10)));

    mvc.perform(get("/api/bots/b_1/automations"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].key").value("daily-reminder"))
        .andExpect(jsonPath("$[0].configSchema").isEmpty())
        .andExpect(jsonPath("$[1].key").value("order-cutoff"))
        .andExpect(jsonPath("$[1].requiredCapability").value("FOOD_ORDERING"))
        .andExpect(jsonPath("$[1].enabled").value(true))
        .andExpect(jsonPath("$[1].configSchema[0].key").value("enabled"))
        .andExpect(jsonPath("$[1].configSchema[0].type").value("BOOLEAN"))
        .andExpect(jsonPath("$[1].configSchema[1].type").value("INTEGER"))
        .andExpect(jsonPath("$[1].configSchema[1].max").value(23))
        .andExpect(jsonPath("$[1].config.hour").value(10));
  }

  @Test
  void configuresAutomationAndReturnsRefreshedView() throws Exception {
    when(listBotAutomations.list(any())).thenReturn(List.of(orderCutoffView(true, 14)));

    mvc.perform(post("/api/bots/b_1/automations/order-cutoff/config").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"enabled\":true,\"hour\":14,\"minute\":0,\"timezone\":\"Europe/Madrid\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.key").value("order-cutoff"))
        .andExpect(jsonPath("$.config.hour").value(14));
  }

  @Test
  void filesAnAutomationRequest() throws Exception {
    AutomationRequest req = AutomationRequest.open(
        "ar_1", BotId.of("b_1"), USER, BotCategory.HR, "onboarding replies",
        java.time.Instant.parse("2026-06-13T10:00:00Z"));
    when(requestAutomation.request(any())).thenReturn(req);

    mvc.perform(post("/api/bots/b_1/automations/requests").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"description\":\"onboarding replies\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value("ar_1"))
        .andExpect(jsonPath("$.status").value("PENDING"));
  }

  @Test
  void rejectsBlankAutomationRequest() throws Exception {
    mvc.perform(post("/api/bots/b_1/automations/requests").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"description\":\"\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void listsAutomationRequests() throws Exception {
    AutomationRequest req = AutomationRequest.open(
        "ar_1", BotId.of("b_1"), USER, BotCategory.HR, "onboarding replies",
        java.time.Instant.parse("2026-06-13T10:00:00Z"));
    when(listAutomationRequests.list(any())).thenReturn(List.of(req));

    mvc.perform(get("/api/bots/b_1/automations/requests"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value("ar_1"))
        .andExpect(jsonPath("$[0].description").value("onboarding replies"))
        .andExpect(jsonPath("$[0].status").value("PENDING"));
  }
}
