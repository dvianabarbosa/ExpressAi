package com.expressai.web.security;

import com.expressai.application.port.in.ProvisionBackendUserUseCase;
import com.expressai.domain.entity.User;
import com.expressai.domain.valuetype.Email;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public final class InternalApiAuthenticationFilter extends OncePerRequestFilter {

  static final String INTERNAL_TOKEN_HEADER = "X-ExpressAi-Internal-Token";
  static final String USER_EMAIL_HEADER = "X-ExpressAi-User-Email";

  private final ObjectProvider<ProvisionBackendUserUseCase> provisioner;
  private final String internalToken;

  public InternalApiAuthenticationFilter(
      ObjectProvider<ProvisionBackendUserUseCase> provisioner,
      @Value("${expressai.backend.internal-token:}") String internalToken) {
    this.provisioner = provisioner;
    this.internalToken = internalToken;
  }

  boolean isInternalRequest(HttpServletRequest request) {
    return StringUtils.hasText(internalToken)
        && internalToken.equals(request.getHeader(INTERNAL_TOKEN_HEADER));
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !isInternalRequest(request);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request,
      HttpServletResponse response,
      FilterChain filterChain) throws ServletException, IOException {
    String email = request.getHeader(USER_EMAIL_HEADER);
    ProvisionBackendUserUseCase provision = provisioner.getIfAvailable();
    if (StringUtils.hasText(email) && provision != null) {
      try {
        // The internal token authenticates the frontend; the email belongs to a user it has already
        // authenticated. Mirror them into the backend on first sight so billing/metering can resolve
        // them — frontend (NextAuth) and backend keep separate user tables, joined by email.
        User user = provision.ensureExists(Email.of(email));
        AuthenticatedUser principal = new AuthenticatedUser(
            user.id(),
            user.email().value(),
            user.passwordHash().orElse(""),
            user.hasVerifiedEmail(),
            List.of());
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities()));
      } catch (IllegalArgumentException ignored) {
        // Malformed email — leave unauthenticated; the normal authorization path returns 401/403.
      }
    }

    filterChain.doFilter(request, response);
  }
}
