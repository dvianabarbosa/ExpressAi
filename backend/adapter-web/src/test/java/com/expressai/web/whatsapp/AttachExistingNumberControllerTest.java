package com.expressai.web.whatsapp;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.AttachExistingWhatsappNumberUseCase;
import com.expressai.application.port.in.AttachExistingWhatsappNumberUseCase.Command;
import com.expressai.application.port.out.WabaLookupException;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AttachExistingNumberController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
@TestPropertySource(properties = "expressai.admin.emails=ops@expressai.test")
class AttachExistingNumberControllerTest {

  private static final String BODY =
      "{\"botId\":\"bot-1\",\"wabaId\":\"1072419082066023\",\"phoneNumberId\":\"1252791134588536\"}";

  @Autowired MockMvc mvc;

  @MockitoBean AttachExistingWhatsappNumberUseCase attach;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @AfterEach
  void clear() {
    SecurityContextHolder.clearContext();
  }

  private static void signIn(String email) {
    AuthenticatedUser principal =
        new AuthenticatedUser(UserId.of("u_me"), email, "$h", true, List.of());
    SecurityContext ctx = SecurityContextHolder.createEmptyContext();
    ctx.setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    SecurityContextHolder.setContext(ctx);
  }

  @Test
  void operatorAttachesTheNumber() throws Exception {
    signIn("OPS@expressai.test");
    Bot bot = Bot.create(BotId.of("bot-1"), UserId.of("u_me"), "DemoShop", "x",
        Instant.parse("2026-10-22T10:00:00Z"));
    bot.attachWhatsappPhoneNumber("1252791134588536", "34600000093",
        Instant.parse("2026-10-22T10:00:00Z"));
    when(attach.attach(any())).thenReturn(bot);

    mvc.perform(post("/api/whatsapp/attach-existing").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(BODY))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CONNECTED"));
    verify(attach).attach(new Command(UserId.of("u_me"), BotId.of("bot-1"),
        "1072419082066023", "1252791134588536"));
  }

  @Test
  void anyoneElseIsForbidden() throws Exception {
    signIn("owner@shop.test");

    mvc.perform(post("/api/whatsapp/attach-existing").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(BODY))
        .andExpect(status().isForbidden());
    verifyNoInteractions(attach);
  }

  @Test
  void metasRefusalIsABadGatewayWithMetasMessage() throws Exception {
    signIn("ops@expressai.test");
    when(attach.attach(any())).thenThrow(new WabaLookupException("Unsupported get request", null));

    mvc.perform(post("/api/whatsapp/attach-existing").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(BODY))
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.message").value("Unsupported get request"));
  }
}
