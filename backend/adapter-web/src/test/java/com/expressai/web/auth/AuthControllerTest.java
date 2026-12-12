package com.expressai.web.auth;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.ForgotPasswordUseCase;
import com.expressai.application.port.in.ResendVerificationUseCase;
import com.expressai.application.port.in.ResetPasswordUseCase;
import com.expressai.application.port.in.SignUpUserUseCase;
import com.expressai.application.port.in.VerifyEmailUseCase;
import com.expressai.domain.exception.EmailAlreadyRegisteredException;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.WebSecurityConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AuthController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class})
class AuthControllerTest {

  @Autowired MockMvc mvc;

  @MockitoBean SignUpUserUseCase signUpUseCase;
  @MockitoBean VerifyEmailUseCase verifyEmailUseCase;
  @MockitoBean ResendVerificationUseCase resendVerificationUseCase;
  @MockitoBean ForgotPasswordUseCase forgotPasswordUseCase;
  @MockitoBean ResetPasswordUseCase resetPasswordUseCase;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @Test
  void signupReturnsCreatedWithVerifiedFlag() throws Exception {
    when(signUpUseCase.signUp(any())).thenReturn(
        new SignUpUserUseCase.Result(UserId.of("u1"), false));

    mvc.perform(post("/api/auth/signup")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"alice@example.com\",\"password\":\"hunter2hunter\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.verified").value(false));
  }

  @Test
  void signupRejectsShortPassword() throws Exception {
    mvc.perform(post("/api/auth/signup")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"alice@example.com\",\"password\":\"short\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("validation_error"));
  }

  @Test
  void signupRejectsInvalidEmail() throws Exception {
    mvc.perform(post("/api/auth/signup")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"not-an-email\",\"password\":\"hunter2hunter\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("validation_error"));
  }

  @Test
  void signupReturns409OnDuplicateCredentials() throws Exception {
    when(signUpUseCase.signUp(any())).thenThrow(
        new EmailAlreadyRegisteredException(Email.of("alice@example.com")));

    mvc.perform(post("/api/auth/signup")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"alice@example.com\",\"password\":\"hunter2hunter\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("conflict"));
  }

  @Test
  void loginReturnsSessionAfterAuthentication() throws Exception {
    AuthenticatedUser principal = new AuthenticatedUser(
        UserId.of("u1"), "alice@example.com", "$h", true, List.of());
    UsernamePasswordAuthenticationToken authed =
        new UsernamePasswordAuthenticationToken(principal, null, List.of());
    when(authenticationManager.authenticate(any())).thenReturn(authed);

    mvc.perform(post("/api/auth/login")
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"alice@example.com\",\"password\":\"hunter2hunter\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.userId").value("u1"))
        .andExpect(jsonPath("$.email").value("alice@example.com"))
        .andExpect(jsonPath("$.emailVerified").value(true));
  }

  @Test
  void loginReturns401ForBadCredentials() throws Exception {
    when(authenticationManager.authenticate(any()))
        .thenThrow(new BadCredentialsException("nope"));

    mvc.perform(post("/api/auth/login")
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"alice@example.com\",\"password\":\"wrong-pass\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("unauthorized"));
  }

  @Test
  void sessionReturns401WhenUnauthenticated() throws Exception {
    mvc.perform(get("/api/auth/session"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void verifyEmailReturnsResultName() throws Exception {
    when(verifyEmailUseCase.verify(any())).thenReturn(VerifyEmailUseCase.Result.VERIFIED);

    mvc.perform(post("/api/auth/verify-email")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"alice@example.com\",\"token\":\"tok\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.result").value("verified"));
  }

  @Test
  void resendVerificationDelegatesToUseCaseAndReturnsGenericOk() throws Exception {
    mvc.perform(post("/api/auth/resend-verification")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"alice@example.com\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ok").value(true));

    verify(resendVerificationUseCase).resend(any());
  }

  @Test
  void forgotPasswordDelegatesAndReturnsGenericOk() throws Exception {
    mvc.perform(post("/api/auth/forgot-password")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"alice@example.com\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ok").value(true));

    verify(forgotPasswordUseCase).requestReset(any());
  }

  @Test
  void resetPasswordReturnsBadRequestOnInvalidToken() throws Exception {
    when(resetPasswordUseCase.reset(any())).thenReturn(ResetPasswordUseCase.Result.INVALID_TOKEN);

    mvc.perform(post("/api/auth/reset-password")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"a@b.com\",\"token\":\"tok\",\"password\":\"hunter2hunter\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("invalid_token"));
  }

  @Test
  void resetPasswordSucceedsOnOkResult() throws Exception {
    when(resetPasswordUseCase.reset(any())).thenReturn(ResetPasswordUseCase.Result.OK);

    mvc.perform(post("/api/auth/reset-password")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"a@b.com\",\"token\":\"tok\",\"password\":\"hunter2hunter\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ok").value(true));
  }
}
