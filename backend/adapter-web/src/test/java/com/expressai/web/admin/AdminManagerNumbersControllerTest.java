package com.expressai.web.admin;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.ManagerPoolUseCase;
import com.expressai.application.port.out.ManagerPool;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebSecurityConfig;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(controllers = AdminManagerNumbersController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
@TestPropertySource(properties = "expressai.admin.emails=ops@expressai.test")
class AdminManagerNumbersControllerTest {
  @Autowired MockMvc mvc;
  @MockitoBean ManagerPoolUseCase pool;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @AfterEach void clear() {
    SecurityContextHolder.clearContext();
  }

  private static void signIn(String email) {
    var principal = new AuthenticatedUser(UserId.of("u_me"), email, "$h", true, List.of());
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    SecurityContextHolder.setContext(context);
  }

  private ResultActions change(String body) throws Exception {
    return mvc.perform(post("/api/admin/manager-numbers").with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content(body));
  }

  @Test void customersReachNothing() throws Exception {
    signIn("owner@shop.test");
    mvc.perform(get("/api/admin/manager-numbers")).andExpect(status().isForbidden());
    for (String action : List.of("add", "capacity", "assign", "unassign", "remove", "template")) {
      change("{\"action\":\"" + action + "\",\"phoneId\":\"2\",\"userId\":\"u_me\",\"capacity\":1}")
          .andExpect(status().isForbidden());
    }
    verifyNoInteractions(pool);
  }

  @Test void operatorSeesAndChangesTheList() throws Exception {
    signIn("OPS@expressai.test");
    when(pool.inventory()).thenReturn(new ManagerPoolUseCase.Inventory(
        List.of(new ManagerPool.Entry("2", "1", "34911", 1, 1)),
        List.of(new ManagerPool.Account("a", "a@x.test", "2", false))));
    mvc.perform(get("/api/admin/manager-numbers")).andExpect(status().isOk())
        .andExpect(jsonPath("$.numbers[0].digits").value("34911"))
        .andExpect(jsonPath("$.accounts[0].phoneId").value("2"));
    change("{\"action\":\"add\",\"phoneId\":\"2\",\"wabaId\":\"1\",\"userId\":\"a\",\"pin\":\"135790\"}")
        .andExpect(status().isNoContent());
    verify(pool).add("1", "2", 1, "135790", UserId.of("a"));
    change("{\"action\":\"add\",\"phoneId\":\"2\",\"wabaId\":\"1\",\"userId\":null}")
        .andExpect(status().isNoContent());
    verify(pool).add("1", "2", 1, null, null);
    change("{\"action\":\"unassign\",\"phoneId\":\"2\",\"userId\":\"a\"}").andExpect(status().isNoContent());
    change("{\"action\":\"template\",\"phoneId\":\"2\"}").andExpect(status().isNoContent());
    verify(pool).template("2");
    verify(pool).unassign(UserId.of("a"), "2");
    change("{\"action\":\"unassign\",\"phoneId\":\"2\"}").andExpect(status().isBadRequest());
    change("{\"action\":\"other\",\"phoneId\":\"2\"}").andExpect(status().isBadRequest());
  }

  @Test void refusalsCarryTheirReason() throws Exception {
    signIn("ops@expressai.test");
    doThrow(new AssistantConflictException("manager_on_app", "On the app."))
        .when(pool).add(any(), any(), org.mockito.ArgumentMatchers.anyInt(), any(), any());
    change("{\"action\":\"add\",\"phoneId\":\"2\",\"wabaId\":\"1\"}").andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("manager_on_app"));
  }
}
