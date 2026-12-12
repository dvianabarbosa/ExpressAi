package com.expressai.web.demo;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.DemoRequestRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.DemoRequest;
import com.expressai.domain.valuetype.Email;
import com.expressai.web.error.RestExceptionHandler;
import com.expressai.web.security.WebSecurityConfig;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = DemoRequestController.class)
@Import({WebSecurityConfig.class, RestExceptionHandler.class})
class DemoRequestControllerTest {

  @Autowired MockMvc mvc;

  @MockitoBean DemoRequestRepository demoRequestRepository;
  @MockitoBean IdGenerator idGenerator;
  @MockitoBean Clock clock;
  @MockitoBean AuthenticationManager authenticationManager;
  @MockitoBean UserDetailsService userDetailsService;

  @Test
  void submitPersistsDemoRequestAndReturnsCreated() throws Exception {
    when(idGenerator.newId()).thenReturn("dr_1");
    when(clock.now()).thenReturn(Instant.parse("2026-04-29T10:00:00Z"));
    when(demoRequestRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    mvc.perform(post("/api/demo-requests")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Alice Lead\",\"email\":\"alice@startup.com\",\"message\":\"Pilot interest\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value("dr_1"))
        .andExpect(jsonPath("$.email").value("alice@startup.com"))
        .andExpect(jsonPath("$.message").value("Pilot interest"));
  }

  @Test
  void submitRejectsBlankNameAndInvalidEmail() throws Exception {
    mvc.perform(post("/api/demo-requests")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"\",\"email\":\"not-an-email\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("validation_error"));
  }

  @Test
  void submitWithoutMessageReturnsNullMessage() throws Exception {
    when(idGenerator.newId()).thenReturn("dr_2");
    when(clock.now()).thenReturn(Instant.parse("2026-04-29T10:00:00Z"));
    when(demoRequestRepository.save(any())).thenAnswer(inv -> {
      DemoRequest dr = inv.getArgument(0);
      return DemoRequest.submit(dr.id(), dr.name(), Email.of(dr.email().value()), null, dr.createdAt());
    });

    mvc.perform(post("/api/demo-requests")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Bob\",\"email\":\"bob@startup.com\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.message").doesNotExist());
  }
}
