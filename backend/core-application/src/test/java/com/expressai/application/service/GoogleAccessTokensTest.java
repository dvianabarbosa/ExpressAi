package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Integration.OAuthTokens;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The refresh-on-expiry helper the three Google callers share (customer chat, owner agent,
 *  calendar picker). Extracted 2026-09-05 when the picker became the third copy. */
@ExtendWith(MockitoExtension.class)
class GoogleAccessTokensTest {

  private static final Instant NOW = Instant.parse("2026-09-05T10:00:00Z");

  @Mock private IntegrationRepository integrations;
  @Mock private GoogleOAuthClient googleOAuthClient;
  @Mock private Clock clock;

  private GoogleAccessTokens tokens;

  @BeforeEach
  void setUp() {
    tokens = new GoogleAccessTokens(integrations, googleOAuthClient, clock);
    when(clock.now()).thenReturn(NOW);
  }

  private static Integration calendarWith(OAuthTokens t) {
    Integration cal = Integration.placeholder(
        IntegrationId.of("i-1"), BotId.of("b-1"), IntegrationType.GOOGLE_CALENDAR);
    cal.connect(t);
    return cal;
  }

  @Test
  void aFreshTokenIsReturnedAsIsWithoutTouchingGoogleOrTheRepository() {
    Integration cal = calendarWith(OAuthTokens.of("acc-fresh", "ref", NOW.plusSeconds(3600)));

    assertThat(tokens.accessToken(cal)).isEqualTo("acc-fresh");
    verify(googleOAuthClient, never()).refresh(any());
    verify(integrations, never()).save(any());
  }

  @Test
  void anExpiredTokenIsRefreshedPersistedAndReturned() {
    Integration cal = calendarWith(OAuthTokens.of("acc-old", "ref-old", NOW.minusSeconds(5)));
    cal.chooseCalendar("abc@group.calendar.google.com", "Reservas");
    when(googleOAuthClient.refresh(any()))
        .thenReturn(OAuthTokens.of("acc-new", "ref-new", NOW.plusSeconds(3600)));

    assertThat(tokens.accessToken(cal)).isEqualTo("acc-new");
    verify(googleOAuthClient).refresh(OAuthTokens.of("acc-old", "ref-old", NOW.minusSeconds(5)));
    verify(integrations).save(cal);
    assertThat(cal.tokens().orElseThrow().accessToken()).isEqualTo("acc-new");
    // The refresh must not cost the owner their calendar choice.
    assertThat(cal.calendarId()).contains("abc@group.calendar.google.com");
  }
}
