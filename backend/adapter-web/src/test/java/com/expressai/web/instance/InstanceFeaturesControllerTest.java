package com.expressai.web.instance;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.domain.id.UserId;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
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

class InstanceFeaturesControllerTest {

  private static void signIn() {
    AuthenticatedUser principal =
        new AuthenticatedUser(UserId.of("u_me"), "owner@shop.test", "$h", true, List.of());
    SecurityContext ctx = SecurityContextHolder.createEmptyContext();
    ctx.setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    SecurityContextHolder.setContext(ctx);
  }

  /** Nothing configured: every feature off, and the endpoint still answers. */
  @Nested
  @WebMvcTest(controllers = InstanceFeaturesController.class)
  @Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
      CurrentUserArgumentResolver.class})
  class Unconfigured {
    @Autowired MockMvc mvc;
    @MockitoBean AuthenticationManager authenticationManager;
    @MockitoBean UserDetailsService userDetailsService;

    @AfterEach
    void clear() {
      SecurityContextHolder.clearContext();
    }

    @Test
    void everyFeatureIsOffWhenNothingIsConfigured() throws Exception {
      signIn();
      mvc.perform(get("/api/instance/features"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.managerWhatsapp").value(false))
          .andExpect(jsonPath("$.whatsapp").value(false))
          .andExpect(jsonPath("$.instagram").value(false))
          .andExpect(jsonPath("$.google").value(false))
          .andExpect(jsonPath("$.stripeConnect").value(false))
          .andExpect(jsonPath("$.voice").value(false))
          .andExpect(jsonPath("$.objectStorage").value(false))
          .andExpect(jsonPath("$.platformMail").value(false))
          .andExpect(jsonPath("$.platformAi.anthropic").value(false))
          .andExpect(jsonPath("$.platformAi.openai").value(false))
          .andExpect(jsonPath("$.platformAi.gemini").value(false));
    }

    @Test
    void requiresASignedInUser() throws Exception {
      mvc.perform(get("/api/instance/features")).andExpect(status().isUnauthorized());
    }
  }

  /** Everything configured with recognisable values: only booleans come back, never the values. */
  @Nested
  @WebMvcTest(controllers = InstanceFeaturesController.class, properties = {
      "expressai.manager.phone-number-id=SECRET-manager",
      "expressai.manager.number=34555",
      "expressai.whatsapp.waba.access-token=SECRET-waba-token",
      "expressai.whatsapp.embedded-signup.app-id=SECRET-meta-app-id",
      "expressai.whatsapp.embedded-signup.app-secret=SECRET-meta-app-secret",
      "expressai.whatsapp.embedded-signup.config-id=SECRET-config-id",
      "expressai.instagram.app-id=SECRET-ig-id",
      "expressai.instagram.app-secret=SECRET-ig-secret",
      "expressai.instagram.redirect-uri=https://secret.example.org/cb",
      "expressai.google.client-id=SECRET-google-id",
      "expressai.google.client-secret=SECRET-google-secret",
      "expressai.stripe.api-key=SECRET-sk",
      "expressai.stripe.connect-client-id=SECRET-ca",
      "expressai.stripe.oauth-redirect-url=https://secret.example.org/stripe",
      "expressai.voice.sip.hostname=secret-sip.example.org",
      "expressai.s3.access-key-id=SECRET-akid",
      "expressai.s3.secret-access-key=SECRET-aws",
      "expressai.s3.region=secret-region-1",
      "expressai.s3.bucket=secret-bucket",
      "expressai.mail.from=secret-from@example.org",
      "expressai.ai.anthropic.api-key=SECRET-anthropic",
      "expressai.ai.openai.api-key=SECRET-openai",
      "expressai.instagram-lab.gemini-api-key=SECRET-gemini"})
  @Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
      CurrentUserArgumentResolver.class})
  class FullyConfigured {
    @Autowired MockMvc mvc;
    @MockitoBean AuthenticationManager authenticationManager;
    @MockitoBean UserDetailsService userDetailsService;

    @AfterEach
    void clear() {
      SecurityContextHolder.clearContext();
    }

    @Test
    void reportsEveryFeatureOnAndLeaksNoValue() throws Exception {
      signIn();
      mvc.perform(get("/api/instance/features"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.managerWhatsapp").value(true))
          .andExpect(jsonPath("$.whatsapp").value(true))
          .andExpect(jsonPath("$.instagram").value(true))
          .andExpect(jsonPath("$.google").value(true))
          .andExpect(jsonPath("$.stripeConnect").value(true))
          .andExpect(jsonPath("$.voice").value(true))
          .andExpect(jsonPath("$.objectStorage").value(true))
          .andExpect(jsonPath("$.platformMail").value(true))
          .andExpect(jsonPath("$.platformAi.anthropic").value(true))
          .andExpect(jsonPath("$.platformAi.openai").value(true))
          .andExpect(jsonPath("$.platformAi.gemini").value(true))
          .andExpect(content().string(not(containsString("SECRET"))))
          .andExpect(content().string(not(containsString("example.org"))))
          .andExpect(content().string(not(containsString("secret-"))));
    }
  }

  /** A half-configured provider counts as off; the Instagram kill-switch overrides credentials. */
  @Nested
  @WebMvcTest(controllers = InstanceFeaturesController.class, properties = {
      "expressai.whatsapp.waba.access-token=t",
      "expressai.whatsapp.embedded-signup.app-id=a",
      "expressai.google.client-id=only-the-id",
      "expressai.instagram.app-id=a",
      "expressai.instagram.app-secret=s",
      "expressai.instagram.redirect-uri=https://x.example/cb",
      "expressai.features.instagram-enabled=false",
      "expressai.voice.sip.hostname=sip.example.org"})
  @Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
      CurrentUserArgumentResolver.class})
  class PartiallyConfigured {
    @Autowired MockMvc mvc;
    @MockitoBean AuthenticationManager authenticationManager;
    @MockitoBean UserDetailsService userDetailsService;

    @AfterEach
    void clear() {
      SecurityContextHolder.clearContext();
    }

    @Test
    void incompleteCredentialsAndKillSwitchesTurnFeaturesOff() throws Exception {
      signIn();
      mvc.perform(get("/api/instance/features"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.managerWhatsapp").value(false))
          .andExpect(jsonPath("$.whatsapp").value(false))
          .andExpect(jsonPath("$.google").value(false))
          .andExpect(jsonPath("$.instagram").value(false))
          // SIP host alone is not enough: calling needs WhatsApp itself.
          .andExpect(jsonPath("$.voice").value(false));
    }
  }
}
