package com.expressai.web.account;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.ConfirmOwnerLinkUseCase;
import com.expressai.application.port.in.ConfirmOwnerLinkUseCase.LinkPreview;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The confirm endpoints are reached from the email link on any device — no dashboard session,
 *  so every test here runs anonymous on purpose. The unguessable token IS the credential. */
@WebMvcTest(controllers = OwnerLinkConfirmController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class OwnerLinkConfirmControllerTest {

  @Autowired MockMvc mvc;

  @MockitoBean ConfirmOwnerLinkUseCase confirmLink;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @Test
  void previewIsPublicAndReturnsBotAndMaskedPhone() throws Exception {
    when(confirmLink.preview("tok-1"))
        .thenReturn(Optional.of(new LinkPreview("Helper", "••••••••999")));

    mvc.perform(get("/api/owner-link/confirm/tok-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.botName").value("Helper"))
        .andExpect(jsonPath("$.maskedPhone").value("••••••••999"));
  }

  @Test
  void previewOfUnknownTokenIs404() throws Exception {
    when(confirmLink.preview("stale")).thenReturn(Optional.empty());

    mvc.perform(get("/api/owner-link/confirm/stale")).andExpect(status().isNotFound());
  }

  @Test
  void confirmIsPublicNeedsNoCsrfAndLinks() throws Exception {
    when(confirmLink.confirm("tok-1"))
        .thenReturn(Optional.of(new LinkPreview("Helper", "••••••••999")));

    mvc.perform(post("/api/owner-link/confirm/tok-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.botName").value("Helper"));
  }

  @Test
  void confirmOfUnknownTokenIs404() throws Exception {
    when(confirmLink.confirm("stale")).thenReturn(Optional.empty());

    mvc.perform(post("/api/owner-link/confirm/stale")).andExpect(status().isNotFound());
  }
}
