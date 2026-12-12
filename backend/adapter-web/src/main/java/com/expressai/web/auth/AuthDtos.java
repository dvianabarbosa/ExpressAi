package com.expressai.web.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

  private AuthDtos() {}

  public record SignupRequest(
      @NotBlank @Email String email,
      @NotBlank @Size(min = 8, max = 100) String password) {}

  public record SignupResponse(boolean verified) {}

  public record LoginRequest(
      @NotBlank @Email String email,
      @NotBlank String password) {}

  public record SessionResponse(String userId, String email, boolean emailVerified) {}

  public record VerifyEmailRequest(@NotBlank @Email String email, @NotBlank String token) {}

  public record VerifyEmailResponse(String result) {}

  public record EmailOnlyRequest(@NotBlank @Email String email) {}

  public record GenericOk(boolean ok) {}

  public record ResetPasswordRequest(
      @NotBlank @Email String email,
      @NotBlank String token,
      @NotBlank @Size(min = 8, max = 100) String password) {}
}
