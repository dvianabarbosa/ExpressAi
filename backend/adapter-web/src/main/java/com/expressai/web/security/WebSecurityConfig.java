package com.expressai.web.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

@Configuration
public class WebSecurityConfig {

  /**
   * Public REST API ({@code /api/v1/**}), authenticated by per-bot API key — stateless, no CSRF,
   * no session. Must out-rank the internal chain: {@code /api/**} matches these paths too.
   */
  @Bean
  @Order(1)
  SecurityFilterChain publicApiFilterChain(
      HttpSecurity http, ApiKeyAuthenticationFilter apiKeyAuthenticationFilter) throws Exception {
    http
        .securityMatcher("/api/v1/**")
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .csrf(AbstractHttpConfigurer::disable)
        .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
        .exceptionHandling(ex -> ex
            .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
        .formLogin(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .addFilterBefore(apiKeyAuthenticationFilter, AuthorizationFilter.class);
    return http.build();
  }

  @Bean
  @Order(2)
  SecurityFilterChain filterChain(
      HttpSecurity http,
      InternalApiAuthenticationFilter internalApiAuthenticationFilter) throws Exception {
    CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();
    csrfHandler.setCsrfRequestAttributeName(null);

    http
        .securityMatcher("/api/**")
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
        .csrf(csrf -> csrf
            .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
            .csrfTokenRequestHandler(csrfHandler)
            .ignoringRequestMatchers(
                "/api/webhooks/**",
                "/api/demo-requests",
                // Confirmed from the email link on any device — no session, no CSRF cookie;
                // the unguessable token in the path is the credential.
                "/api/owner-link/confirm/*",
                "/api/manager-link/confirm/*",
                "/api/auth/signup",
                "/api/auth/login",
                "/api/auth/verify-email",
                "/api/auth/resend-verification",
                "/api/auth/forgot-password",
                "/api/auth/reset-password")
            .ignoringRequestMatchers(internalApiAuthenticationFilter::isInternalRequest))
        .authorizeHttpRequests(auth -> auth
            .requestMatchers(
                "/api/auth/signup",
                "/api/auth/login",
                "/api/auth/verify-email",
                "/api/auth/resend-verification",
                "/api/auth/forgot-password",
                "/api/auth/reset-password",
                "/api/auth/session",
                "/api/auth/logout").permitAll()
            .requestMatchers(HttpMethod.POST, "/api/demo-requests").permitAll()
            .requestMatchers("/api/owner-link/confirm/*", "/api/manager-link/confirm/*").permitAll()
            .requestMatchers("/api/webhooks/**").permitAll()
            .requestMatchers(HttpMethod.GET, "/api/google/callback").permitAll()
            .requestMatchers(HttpMethod.GET, "/api/stripe/connect/callback").permitAll()
            // Short-URL → Stripe Checkout redirect. PaymentId is a UUID so the link is
            // unguessable; the Stripe URL itself carries the authenticated fid fragment.
            .requestMatchers(HttpMethod.GET, "/api/checkout/*").permitAll()
            // The same for a visitor of the landing page, who has no account yet.
            // The voice-call agent is a platform service, not a user — no session, no
            // X-ExpressAi-User-Email header, so InternalApiAuthenticationFilter never populates
            // an Authentication for it. Authorize directly on the internal token instead of
            // falling through to anyRequest().authenticated(), which would 401 every call.
            .requestMatchers("/api/internal/voice/**", "/api/internal/start/**").access((authSupplier, ctx) ->
                new AuthorizationDecision(
                    internalApiAuthenticationFilter.isInternalRequest(ctx.getRequest())))
            .anyRequest().authenticated())
        .exceptionHandling(ex -> ex
            .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
        .formLogin(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable);

    http.addFilterBefore(internalApiAuthenticationFilter, AuthorizationFilter.class);

    http.headers(h -> h
        .contentTypeOptions(c -> {})
        .frameOptions(f -> f.deny())
        .httpStrictTransportSecurity(hsts -> hsts.maxAgeInSeconds(31536000).includeSubDomains(true)));

    return http.build();
  }

  @Bean
  AuthenticationManager authenticationManager(
      UserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
    DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
    provider.setUserDetailsService(userDetailsService);
    provider.setPasswordEncoder(passwordEncoder);
    return new ProviderManager(provider);
  }

  /** Mirrors {@code BCryptPasswordHasher} from adapter-external so Spring Security validates
   *  passwords against the same hashes the application layer produces. */
  @Bean
  PasswordEncoder passwordEncoder() {
    return new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();
  }

  /** Marker so the configured filter chain can advertise its content negotiation. */
  @SuppressWarnings("unused")
  private static final MediaType JSON = MediaType.APPLICATION_JSON;
}
