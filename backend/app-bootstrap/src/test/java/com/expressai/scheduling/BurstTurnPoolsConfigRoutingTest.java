package com.expressai.scheduling;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Regression test for the {@code taskScheduler} bean in {@link BurstTurnPoolsConfig}.
 *
 *  <p>Boot only auto-configures its own default {@code taskScheduler} bean when there is no other
 *  {@code TaskScheduler} candidate in the context ({@code TaskSchedulerConfiguration} is
 *  {@code @ConditionalOnMissingBean}). {@code BurstTurnPoolsConfig} introduces
 *  {@code burstTurnScheduler}, a second candidate — without an explicit bean literally named
 *  {@code taskScheduler} to disambiguate, Spring's {@code TaskSchedulerRouter} falls back to the
 *  single unique {@code TaskScheduler} bean it finds, which would be {@code burstTurnScheduler}.
 *  Every unqualified {@code @Scheduled} method in the app — i.e. every scheduler in this package
 *  except {@link PendingAiTurnScheduler} itself — would then silently run on the single-threaded
 *  burst-tick pool instead of its own default scheduler.
 *
 *  <p>This test proves the disambiguation actually works end-to-end, using a minimal
 *  {@link ApplicationContextRunner} context rather than the full application (no database, no
 *  Testcontainers): it registers its own unqualified {@code @Scheduled} probe — standing in for
 *  {@code DailyReminderScheduler} / {@code WebhookDeliveryScheduler} /
 *  {@code InstagramTokenRefreshScheduler}, none of which specify {@code scheduler=} — and asserts
 *  it runs on a thread other than {@code burst-tick-*}. As a positive control, a second probe pins
 *  itself to {@code burstTurnScheduler} by name (mirroring {@link PendingAiTurnScheduler}) and is
 *  asserted TO run on {@code burst-tick-*}, confirming the qualified path still works.
 *
 *  <p>Delete the {@code taskScheduler} bean from {@code BurstTurnPoolsConfig} and
 *  {@code unqualifiedScheduledTaskDoesNotResolveToTheBurstTickPool} goes red. */
class BurstTurnPoolsConfigRoutingTest {

  private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
      .withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class))
      .withUserConfiguration(SchedulingEnabled.class, BurstTurnPoolsConfig.class, Probes.class);

  @Test
  void unqualifiedScheduledTaskDoesNotResolveToTheBurstTickPool() throws InterruptedException {
    contextRunner.run(context -> {
      UnqualifiedProbe probe = context.getBean(UnqualifiedProbe.class);
      assertThat(probe.fired.await(5, TimeUnit.SECONDS))
          .as("unqualified @Scheduled probe never fired")
          .isTrue();
      assertThat(probe.threadName.get())
          .as("unqualified @Scheduled methods (like DailyReminderScheduler, "
              + "WebhookDeliveryScheduler, InstagramTokenRefreshScheduler) must not be routed onto "
              + "the dedicated burst-tick pool")
          .doesNotStartWith("burst-tick-");
    });
  }

  @Test
  void qualifiedBurstTickStillResolvesToTheBurstTickPool() throws InterruptedException {
    contextRunner.run(context -> {
      QualifiedProbe probe = context.getBean(QualifiedProbe.class);
      assertThat(probe.fired.await(5, TimeUnit.SECONDS))
          .as("burstTurnScheduler-qualified probe never fired")
          .isTrue();
      assertThat(probe.threadName.get())
          .as("a @Scheduled method that explicitly asks for burstTurnScheduler must still get it")
          .startsWith("burst-tick-");
    });
  }

  @Configuration(proxyBeanMethods = false)
  @EnableScheduling
  static class SchedulingEnabled {}

  @Configuration(proxyBeanMethods = false)
  static class Probes {
    @Bean
    UnqualifiedProbe unqualifiedProbe() {
      return new UnqualifiedProbe();
    }

    @Bean
    QualifiedProbe qualifiedProbe() {
      return new QualifiedProbe();
    }
  }

  /** Stands in for the three existing schedulers: no {@code scheduler=} attribute. */
  static class UnqualifiedProbe {
    final AtomicReference<String> threadName = new AtomicReference<>();
    final CountDownLatch fired = new CountDownLatch(1);

    @Scheduled(fixedDelay = 50)
    void tick() {
      threadName.set(Thread.currentThread().getName());
      fired.countDown();
    }
  }

  /** Stands in for {@link PendingAiTurnScheduler}: pins itself to burstTurnScheduler by name. */
  static class QualifiedProbe {
    final AtomicReference<String> threadName = new AtomicReference<>();
    final CountDownLatch fired = new CountDownLatch(1);

    @Scheduled(fixedDelay = 50, scheduler = "burstTurnScheduler")
    void tick() {
      threadName.set(Thread.currentThread().getName());
      fired.countDown();
    }
  }
}
