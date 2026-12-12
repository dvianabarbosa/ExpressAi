package com.expressai.web.bot;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.in.BotContactsUseCase;
import com.expressai.application.port.in.BotContactsUseCase.Directory;
import com.expressai.application.port.in.BotContactsUseCase.PhoneSyncResult;
import com.expressai.domain.entity.BotContact;
import com.expressai.domain.entity.BotContact.Source;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.AuthenticatedUser;
import com.expressai.web.security.CurrentUserArgumentResolver;
import com.expressai.web.security.WebMvcConfig;
import com.expressai.web.security.WebSecurityConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = BotContactController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class, WebMvcConfig.class,
    CurrentUserArgumentResolver.class})
class BotContactControllerTest {

  private static final UserId USER = UserId.of("u_alice");
  private static final BotId BOT = BotId.of("b_1");
  private static final Instant NOW = Instant.parse("2026-09-09T10:00:00Z");

  @Autowired MockMvc mvc;

  @MockitoBean BotContactsUseCase useCase;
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

  private static BotContact contact(boolean muted) {
    return BotContact.create(BOT, E164Phone.of("+34600111222"), "Mamá", Source.PHONE, muted, NOW);
  }

  @Test
  void listReturnsRowsAndSwitchState() throws Exception {
    when(useCase.list(USER, BOT)).thenReturn(new Directory(List.of(contact(true)), true, NOW, true));

    mvc.perform(get("/api/bots/b_1/contacts"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.contacts[0].phone").value("+34600111222"))
        .andExpect(jsonPath("$.contacts[0].name").value("Mamá"))
        .andExpect(jsonPath("$.contacts[0].source").value("PHONE"))
        .andExpect(jsonPath("$.contacts[0].muted").value(true))
        .andExpect(jsonPath("$.phoneContactsSync").value(true))
        .andExpect(jsonPath("$.coexistence").value(true));
  }

  @Test
  void addReturns201() throws Exception {
    when(useCase.add(USER, BOT, "+34600111222", "Mamá")).thenReturn(contact(true));

    mvc.perform(post("/api/bots/b_1/contacts").with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"phone\":\"+34600111222\",\"name\":\"Mamá\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.muted").value(true));
  }

  @Test
  void addWithoutPhoneIs400AndDuplicateIs409() throws Exception {
    mvc.perform(post("/api/bots/b_1/contacts").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}"))
        .andExpect(status().isBadRequest());

    when(useCase.add(any(), any(), any(), any()))
        .thenThrow(new IllegalStateException("Contact already exists"));
    mvc.perform(post("/api/bots/b_1/contacts").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"+34600111222\"}"))
        .andExpect(status().isConflict());
  }

  @Test
  void patchForwardsMutedAndName() throws Exception {
    when(useCase.update(USER, BOT, "+34600111222", false, null)).thenReturn(contact(false));

    mvc.perform(patch("/api/bots/b_1/contacts/+34600111222").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"muted\":false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.muted").value(false));
    verify(useCase).update(eq(USER), eq(BOT), eq("+34600111222"), eq(false), isNull());
  }

  @Test
  void deleteReturns204() throws Exception {
    mvc.perform(delete("/api/bots/b_1/contacts/+34600111222").with(csrf()))
        .andExpect(status().isNoContent());
    verify(useCase).delete(USER, BOT, "+34600111222");
  }

  @Test
  void phoneSyncPutReturnsTheResult() throws Exception {
    when(useCase.setPhoneSync(USER, BOT, true))
        .thenReturn(new PhoneSyncResult(true, false, "Sync already performed"));

    mvc.perform(put("/api/bots/b_1/contacts/phone-sync").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.syncRequested").value(false))
        .andExpect(jsonPath("$.syncRequestError").value("Sync already performed"));
  }

  @Test
  void foreignBotIs403() throws Exception {
    when(useCase.list(any(), any()))
        .thenThrow(new BotOwnershipException(BOT, UserId.of("u_bob"), USER));
    mvc.perform(get("/api/bots/b_1/contacts")).andExpect(status().isForbidden());
  }
}
