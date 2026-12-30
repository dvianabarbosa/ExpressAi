package com.expressai.web.account;

import com.expressai.web.security.AuthenticatedUser;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.ManagerLinkUseCase;
import com.expressai.application.port.in.ManagerInviteUseCase;
import com.expressai.domain.exception.AssistantConflictException;
import org.springframework.http.MediaType;
import com.expressai.application.port.in.ManagerLinkUseCase.Preview;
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
 *  so confirmation runs anonymously. The unguessable token IS the credential. */
@WebMvcTest(controllers = {ManagerLinkController.class, ManagerInviteController.class})
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class ManagerLinkControllerTest {

  @Autowired MockMvc mvc;

  @MockitoBean ManagerLinkUseCase confirmLink;
  @MockitoBean ManagerInviteUseCase invitations;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @Test
  void previewIsPublicAndReturnsAccountAndMaskedPhone() throws Exception {
    when(confirmLink.preview("tok-1"))
        .thenReturn(Optional.of(new Preview("a•••@example.test", "••••••••999")));

    mvc.perform(get("/api/manager-link/confirm/tok-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accountEmail").value("a•••@example.test"))
        .andExpect(jsonPath("$.maskedPhone").value("••••••••999"));
  }

  @Test
  void previewOfUnknownTokenIs404() throws Exception {
    when(confirmLink.preview("stale")).thenReturn(Optional.empty());

    mvc.perform(get("/api/manager-link/confirm/stale")).andExpect(status().isNotFound());
  }

  @Test
  void confirmIsPublicNeedsNoCsrfAndLinks() throws Exception {
    when(confirmLink.confirm("tok-1"))
        .thenReturn(Optional.of(new Preview("a•••@example.test", "••••••••999")));

    mvc.perform(post("/api/manager-link/confirm/tok-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accountEmail").value("a•••@example.test"));
  }

  @Test
  void confirmOfUnknownTokenIs404() throws Exception {
    when(confirmLink.confirm("stale")).thenReturn(Optional.empty());

    mvc.perform(post("/api/manager-link/confirm/stale")).andExpect(status().isNotFound());
  }

  @Test void inviteUsesTheSessionAndOnlyReturnsMaskedStatus() throws Exception {
    String path = "/api/account/manager-invite";
    mvc.perform(get(path)).andExpect(status().isUnauthorized());
    mvc.perform(post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content("{}")).andExpect(status().isUnauthorized());
    UserId user = UserId.of("a");
    var principal = new AuthenticatedUser(user, "a@x.test", "$h", true, List.of());
    var signedIn = org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.user(principal);
    var sent = new ManagerInviteUseCase.Status(ManagerInviteUseCase.State.SENT, "••••456", true, true);
    when(invitations.invite(user, "+34600123456")).thenReturn(sent);
    when(invitations.status(user)).thenReturn(sent);
    mvc.perform(post(path).with(signedIn).contentType(MediaType.APPLICATION_JSON)
        .content("{}")).andExpect(status().isForbidden());
    mvc.perform(post(path).with(signedIn).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content("{\"phone\":\"+34600123456\",\"userId\":\"b\"}")).andExpect(status().isOk())
        .andExpect(jsonPath("$.maskedPhone").value("••••456"))
        .andExpect(jsonPath("$.phone").doesNotExist()).andExpect(jsonPath("$.token").doesNotExist());
    mvc.perform(get(path).with(signedIn).param("userId", "b")).andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("SENT")).andExpect(jsonPath("$.available").value(true))
        .andExpect(jsonPath("$.templateReady").value(true));
    when(invitations.invite(user, "bad")).thenThrow(
        new AssistantConflictException("manager_invalid_phone", "Invalid phone."));
    mvc.perform(post(path).with(signedIn).with(csrf()).contentType(MediaType.APPLICATION_JSON)
        .content("{\"phone\":\"bad\"}")).andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("manager_invalid_phone"));
  }

  @Test void accountNeedsASession() throws Exception {
    mvc.perform(get("/api/account/manager-link")).andExpect(status().isUnauthorized());
  }

  @Test void accountAlwaysComesFromTheSession() throws Exception {
    UserId user = UserId.of("a");
    var principal = new AuthenticatedUser(user, "a@x.test", "$h", true, List.of());
    var signedIn = org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.user(principal);
    when(confirmLink.status(user)).thenReturn(
        new ManagerLinkUseCase.Status(true, "34555", true, false, null, null));
    mvc.perform(get("/api/account/manager-link").with(signedIn).param("userId", "b"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.available").value(true))
        .andExpect(jsonPath("$.number").value("34555"))
        .andExpect(jsonPath("$.linked").value(false))
        .andExpect(jsonPath("$.confirmationEmailAvailable").value(true));
    when(confirmLink.mint(user)).thenReturn(
        new ManagerLinkUseCase.Code("ABCDE-23456", Instant.parse("2026-12-01T10:00:00Z")));
    mvc.perform(post("/api/account/manager-link/code").with(signedIn).param("userId", "b").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("ABCDE-23456"))
        .andExpect(jsonPath("$.expiresAt").isString());
    mvc.perform(delete("/api/account/manager-link").with(signedIn).param("userId", "b").with(csrf()))
        .andExpect(status().isNoContent());
    org.mockito.Mockito.verify(confirmLink).unlink(user);
  }
}
