package com.expressai.web.auth;

import com.expressai.application.port.in.ForgotPasswordUseCase;
import com.expressai.application.port.in.ResendVerificationUseCase;
import com.expressai.application.port.in.ResetPasswordUseCase;
import com.expressai.application.port.in.SignUpUserUseCase;
import com.expressai.application.port.in.VerifyEmailUseCase;
import com.expressai.web.auth.AuthDtos.EmailOnlyRequest;
import com.expressai.web.auth.AuthDtos.GenericOk;
import com.expressai.web.auth.AuthDtos.LoginRequest;
import com.expressai.web.auth.AuthDtos.ResetPasswordRequest;
import com.expressai.web.auth.AuthDtos.SessionResponse;
import com.expressai.web.auth.AuthDtos.SignupRequest;
import com.expressai.web.auth.AuthDtos.SignupResponse;
import com.expressai.web.auth.AuthDtos.VerifyEmailRequest;
import com.expressai.web.auth.AuthDtos.VerifyEmailResponse;
import com.expressai.web.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

  private final SignUpUserUseCase signUpUseCase;
  private final VerifyEmailUseCase verifyEmailUseCase;
  private final ResendVerificationUseCase resendVerificationUseCase;
  private final ForgotPasswordUseCase forgotPasswordUseCase;
  private final ResetPasswordUseCase resetPasswordUseCase;
  private final AuthenticationManager authenticationManager;
  private final SecurityContextRepository securityContextRepository =
      new HttpSessionSecurityContextRepository();

  public AuthController(
      SignUpUserUseCase signUpUseCase,
      VerifyEmailUseCase verifyEmailUseCase,
      ResendVerificationUseCase resendVerificationUseCase,
      ForgotPasswordUseCase forgotPasswordUseCase,
      ResetPasswordUseCase resetPasswordUseCase,
      AuthenticationManager authenticationManager) {
    this.signUpUseCase = signUpUseCase;
    this.verifyEmailUseCase = verifyEmailUseCase;
    this.resendVerificationUseCase = resendVerificationUseCase;
    this.forgotPasswordUseCase = forgotPasswordUseCase;
    this.resetPasswordUseCase = resetPasswordUseCase;
    this.authenticationManager = authenticationManager;
  }

  @PostMapping("/signup")
  @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.CREATED)
  public SignupResponse signup(@Valid @RequestBody SignupRequest request) {
    SignUpUserUseCase.Result result = signUpUseCase.signUp(
        new SignUpUserUseCase.Command(request.email(), request.password()));
    return new SignupResponse(result.verified());
  }

  @PostMapping("/login")
  public SessionResponse login(
      @Valid @RequestBody LoginRequest request,
      HttpServletRequest httpRequest,
      HttpServletResponse httpResponse) {
    Authentication auth = authenticationManager.authenticate(
        new UsernamePasswordAuthenticationToken(request.email(), request.password()));

    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(auth);
    SecurityContextHolder.setContext(context);
    securityContextRepository.saveContext(context, httpRequest, httpResponse);

    AuthenticatedUser principal = (AuthenticatedUser) auth.getPrincipal();
    return new SessionResponse(
        principal.userId().value(), principal.email(), principal.isEnabled());
  }

  @PostMapping("/logout")
  public ResponseEntity<Void> logout(HttpServletRequest request) {
    if (request.getSession(false) != null) {
      request.getSession(false).invalidate();
    }
    SecurityContextHolder.clearContext();
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/session")
  public ResponseEntity<SessionResponse> session() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof AuthenticatedUser principal)) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }
    return ResponseEntity.ok(
        new SessionResponse(principal.userId().value(), principal.email(), principal.isEnabled()));
  }

  @PostMapping("/verify-email")
  public VerifyEmailResponse verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
    VerifyEmailUseCase.Result result = verifyEmailUseCase.verify(
        new VerifyEmailUseCase.Command(request.email(), request.token()));
    return new VerifyEmailResponse(result.name().toLowerCase());
  }

  @PostMapping("/resend-verification")
  public GenericOk resendVerification(@Valid @RequestBody EmailOnlyRequest request) {
    resendVerificationUseCase.resend(new ResendVerificationUseCase.Command(request.email()));
    return new GenericOk(true);
  }

  @PostMapping("/forgot-password")
  public GenericOk forgotPassword(@Valid @RequestBody EmailOnlyRequest request) {
    forgotPasswordUseCase.requestReset(new ForgotPasswordUseCase.Command(request.email()));
    return new GenericOk(true);
  }

  @PostMapping("/reset-password")
  public GenericOk resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
    ResetPasswordUseCase.Result result = resetPasswordUseCase.reset(
        new ResetPasswordUseCase.Command(request.email(), request.token(), request.password()));
    if (result == ResetPasswordUseCase.Result.INVALID_TOKEN) {
      throw new IllegalArgumentException("invalid_token");
    }
    if (result == ResetPasswordUseCase.Result.EXPIRED_TOKEN) {
      throw new IllegalArgumentException("expired_token");
    }
    return new GenericOk(true);
  }
}
