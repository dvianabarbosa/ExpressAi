package com.expressai.web.account;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.ManagerStartUseCase;
import com.expressai.application.port.in.ManagerStartUseCase.Result;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = ManagerStartController.class,
    properties = "expressai.backend.internal-token=inside")
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class ManagerStartControllerTest {
  private static final String PATH = "/api/internal/start";
  @Autowired MockMvc mvc;
  @MockitoBean ManagerStartUseCase starts;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  private static MockHttpServletRequestBuilder inside(MockHttpServletRequestBuilder request, String body) {
    return request.header("X-ExpressAi-Internal-Token", "inside")
        .contentType(MediaType.APPLICATION_JSON).content(body);
  }

  @Test void onlyTheWebAppMayAsk() throws Exception {
    for (var request : new MockHttpServletRequestBuilder[] {get(PATH), post(PATH), post(PATH + "/account"),
        post(PATH).header("X-ExpressAi-Internal-Token", "other")}) {
      int code = mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content("{}"))
          .andReturn().getResponse().getStatus();
      org.assertj.core.api.Assertions.assertThat(code).isIn(401, 403);
    }
    verifyNoInteractions(starts);
  }

  @Test void startsAndSaysOnlyTheState() throws Exception {
    when(starts.available()).thenReturn(true);
    when(starts.start("34600123456", "1.2.3.4")).thenReturn(Result.SENT);
    when(starts.start("34600123456", "9")).thenThrow(
        new AssistantConflictException("manager_start_busy", "Too many starts."));
    when(starts.hasAccount("a@x.test")).thenReturn(true);
    mvc.perform(inside(get(PATH), "")).andExpect(content().json("{\"available\":true}", true));
    mvc.perform(inside(post(PATH), "{\"phone\":\"34600123456\",\"visitor\":\"1.2.3.4\"}"))
        .andExpect(status().isOk()).andExpect(content().json("{\"state\":\"SENT\"}", true));
    mvc.perform(inside(post(PATH), "{\"phone\":\"34600123456\",\"visitor\":\"9\"}"))
        .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("manager_start_busy"));
    mvc.perform(inside(post(PATH + "/account"), "{\"email\":\"a@x.test\"}"))
        .andExpect(content().json("{\"exists\":true}", true));
  }
}
