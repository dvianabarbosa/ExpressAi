package com.expressai.web.instagram;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.ConnectInstagramUseCase;
import com.expressai.application.port.in.DisconnectInstagramUseCase;
import com.expressai.application.port.in.PublishInstagramPostUseCase;
import com.expressai.domain.id.UserId;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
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

@WebMvcTest(controllers = InstagramConnectController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class InstagramConnectControllerTest {

  private static final UserId USER = UserId.of("u_alice");

  @Autowired MockMvc mvc;

  @MockitoBean ConnectInstagramUseCase connect;
  @MockitoBean DisconnectInstagramUseCase disconnect;
  @MockitoBean PublishInstagramPostUseCase publish;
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
  void publishReturnsTheMediaId() throws Exception {
    when(publish.publish(any())).thenReturn("MEDIA_9");

    mvc.perform(post("/api/instagram/publish").with(csrf())
            .contentType("application/json")
            .content("{\"botId\":\"b_1\",\"imageUrl\":\"https://cdn.test/menu.jpg\","
                + "\"caption\":\"Menu de hoy\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.mediaId").value("MEDIA_9"));
  }

  @Test
  void publishRejectsAMissingImageUrl() throws Exception {
    mvc.perform(post("/api/instagram/publish").with(csrf())
            .contentType("application/json")
            .content("{\"botId\":\"b_1\",\"caption\":\"Menu de hoy\"}"))
        .andExpect(status().isBadRequest());

    verify(publish, never()).publish(any());
  }
}
