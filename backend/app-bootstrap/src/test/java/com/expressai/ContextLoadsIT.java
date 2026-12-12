package com.expressai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Smoke test: boot the full Spring application context against a Postgres Testcontainer to
 *  verify every adapter module's beans wire together cleanly. */
@SpringBootTest
@Testcontainers
class ContextLoadsIT {

  @Container
  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  @DynamicPropertySource
  static void registerProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    // Stub external secrets — none of these endpoints are hit during a context-loads test.
    registry.add("expressai.whatsapp.waba.access-token", () -> "test-waba-access-token");
    registry.add("expressai.whatsapp.waba.app-secret", () -> "test-waba-app-secret");
    registry.add("expressai.whatsapp.waba.verify-token", () -> "test-waba-verify-token");
    registry.add("expressai.ai.anthropic.api-key", () -> "test-anthropic-key");
    registry.add("expressai.ai.openai.api-key", () -> "test-openai-key");
    registry.add("expressai.google.client-id", () -> "test-google-client-id");
    registry.add("expressai.google.client-secret", () -> "test-google-client-secret");
  }

  @Test
  void contextLoads() {
    // Spring will fail the test if any bean cannot be wired.
  }

  /** Companion to {@code BurstTurnPoolsConfigRoutingTest}'s isolated slice, but against the REAL
   *  production context this class already boots — so it catches anything the slice cannot, e.g. a
   *  future {@code @Primary} on some other {@code TaskScheduler} bean or a second unrelated one
   *  registered elsewhere in the app. Reuses this class's single context/container boot; costs
   *  nothing beyond letting the probe's 50ms {@code @Scheduled} tick fire once. */
  @Test
  void unqualifiedScheduledMethodsDoNotRunOnTheBurstTickPool() throws InterruptedException {
    assertThat(probe.fired.await(5, TimeUnit.SECONDS))
        .as("unqualified @Scheduled probe never fired")
        .isTrue();
    assertThat(probe.threadName.get())
        .as("unqualified @Scheduled methods (like DailyReminderScheduler, "
            + "WebhookDeliveryScheduler, InstagramTokenRefreshScheduler) must not be routed onto "
            + "the dedicated burst-tick pool, in the real application context")
        .doesNotStartWith("burst-tick-");
  }

  @Autowired private SchedulingProbe probe;

  @TestConfiguration
  static class ProbeConfig {
    @Bean
    SchedulingProbe schedulingProbe() {
      return new SchedulingProbe();
    }
  }

  /** No {@code scheduler=} attribute — stands in for the three real unqualified schedulers. */
  static class SchedulingProbe {
    final AtomicReference<String> threadName = new AtomicReference<>();
    final CountDownLatch fired = new CountDownLatch(1);

    @Scheduled(fixedDelay = 50)
    void tick() {
      threadName.set(Thread.currentThread().getName());
      fired.countDown();
    }
  }
}
