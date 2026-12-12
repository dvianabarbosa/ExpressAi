package com.expressai.scheduling;

import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** Thread pools for the inbound-burst queue, kept separate from every other scheduled job in this
 *  package: those tick once a minute, and a one-second tick that can block behind an LLM call
 *  would delay all of them if they shared a thread. */
@Configuration
public class BurstTurnPoolsConfig {

  @Bean(name = "burstTurnScheduler", destroyMethod = "shutdown")
  // Depends on burstTurnExecutor purely for destruction ordering: Spring destroys singletons in
  // reverse dependency order, so this forces the tick scheduler to stop (no more ticks, so no more
  // submissions) BEFORE the turn executor is torn down. Both pools set
  // waitForTasksToCompleteOnShutdown(true), which makes ExecutorConfigurationSupport skip its
  // early-shutdown call — neither pool stops *accepting* work at context-close on its own, so
  // without this ordering a tick could still be mid-batch when the executor pool it submits into
  // is destroyed first: CallerRunsPolicy no-ops on an already-shut-down pool
  // (`if (!e.isShutdown()) r.run();`), the submitted futures never complete, the tick blocks for
  // the full TICK_JOIN_TIMEOUT (5 min), and those rows sit claimed until the 600s reclaim window
  // — customers waiting up to ten minutes for a reply after every deploy.
  @DependsOn("burstTurnExecutor")
  public ThreadPoolTaskScheduler burstTurnScheduler() {
    ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(1);
    scheduler.setThreadNamePrefix("burst-tick-");
    scheduler.setWaitForTasksToCompleteOnShutdown(true);
    scheduler.setAwaitTerminationSeconds(20);
    return scheduler;
  }

  /** Where the turns themselves run. Bounded on purpose, with CallerRunsPolicy as deliberate
   *  backpressure: if turns are backing up, the tick thread runs one itself and therefore stops
   *  claiming for its duration. That trades tick latency for a bound on in-flight LLM calls,
   *  which is the right way round — the alternative is claiming work faster than it can be
   *  executed.
   *
   *  <p><b>The pool size is load-bearing arithmetic, not a comfort setting.</b> It appears in
   *  {@code RunPendingAiTurnService.TICK_JOIN_TIMEOUT}'s second invariant,
   *  {@code (burst-batch / poolSize) x worst-case turn < burst-reclaim-seconds} — 16 / 4 x 120s =
   *  480s against a 600s reclaim. Shrinking this pool without shrinking {@code burst-batch} lets
   *  a row age past the reclaim window while it queues here, and the next tick then re-claims it
   *  at the same revision and answers the customer twice.
   *
   *  <p>Drains on shutdown so a deploy finishes the turns it already claimed instead of leaving
   *  rows to be reclaimed 600 seconds (ten minutes) later by the next container — see
   *  {@code burstTurnScheduler}'s {@code @DependsOn} for why that reclaim window is not routinely
   *  hit on a normal deploy.
   *
   *  <p>This package now declares multiple {@code Executor} beans ({@code ThreadPoolTaskScheduler}
   *  is itself a {@code SchedulingTaskExecutor}, so {@code burstTurnScheduler} and
   *  {@code taskScheduler} below both count, alongside this one) and none of them is named
   *  {@code taskExecutor}. That means Boot's {@code applicationTaskExecutor} auto-configuration is
   *  suppressed ({@code @ConditionalOnMissingBean(Executor.class)}) AND
   *  {@code AsyncExecutionAspectSupport.getDefaultExecutor} cannot resolve a unique or by-name
   *  candidate for {@code @Async} either. Nothing in this codebase uses {@code @Async} today, so
   *  the blast radius is zero right now — but the first {@code @Async} method anyone adds will
   *  silently fall back to an <em>unbounded</em> {@code SimpleAsyncTaskExecutor} (a new thread per
   *  invocation, no pooling, no queue), not this bounded pool. If you add {@code @Async} anywhere,
   *  give it its own named {@code Executor} bean rather than relying on a default that no longer
   *  exists here. */
  @Bean(name = "burstTurnExecutor", destroyMethod = "shutdown")
  public ThreadPoolTaskExecutor burstTurnExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(4);
    executor.setMaxPoolSize(4);
    executor.setQueueCapacity(200);
    executor.setThreadNamePrefix("burst-turn-");
    executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
    executor.setWaitForTasksToCompleteOnShutdown(true);
    executor.setAwaitTerminationSeconds(30);
    return executor;
  }

  /** Boot's own default {@code taskScheduler} bean is
   *  {@code @ConditionalOnMissingBean({TaskScheduler.class, ScheduledExecutorService.class})}, so
   *  declaring {@code burstTurnScheduler} above silently suppresses it. Without this bean, that
   *  leaves {@code burstTurnScheduler} as the ONLY {@code TaskScheduler} candidate in the context;
   *  Spring's {@code ScheduledAnnotationBeanPostProcessor} resolves its default scheduler for every
   *  unqualified {@code @Scheduled} method (i.e. every scheduler in this package other than
   *  {@link PendingAiTurnScheduler}, which pins itself to {@code burstTurnScheduler} by name) by
   *  looking for a single unique {@code TaskScheduler} bean — and finds this one, hijacking
   *  {@code DailyReminderScheduler}, {@code WebhookDeliveryScheduler} and
   *  {@code InstagramTokenRefreshScheduler} onto the single-threaded burst-tick pool. A tick that
   *  blocks behind an LLM call (or hits the 300s join timeout) would then silently stall their
   *  minute/day-cadence ticks too.
   *
   *  <p>Naming this bean {@code taskScheduler} restores Spring's documented disambiguation path:
   *  with two {@code TaskScheduler} beans present, {@code TaskSchedulerRouter} fails the unique-type
   *  lookup and falls back to the bean named {@code taskScheduler} for anything that didn't ask for
   *  a specific one by name — i.e. exactly the three existing schedulers.
   *
   *  <p>The point of this bean is to restore the status quo for those three unrelated jobs, so it
   *  must be indistinguishable from the {@code ThreadPoolTaskScheduler} Boot's own
   *  {@code TaskSchedulerConfiguration} would have built — every field below mirrors
   *  {@code TaskSchedulingProperties}' defaults exactly, not just pool size: thread name prefix
   *  {@code "scheduling-"} (matches what thread dumps / log greps / alerting already expect), and
   *  {@code awaitTermination} left at {@code TaskSchedulingProperties.Shutdown}'s default of
   *  {@code false} — i.e. {@code waitForTasksToCompleteOnShutdown} is NOT set here, so it stays at
   *  {@code ExecutorConfigurationSupport}'s own default of {@code false}, which takes the
   *  <em>early</em>-shutdown branch at {@code ContextClosedEvent} instead of blocking container
   *  stop on an {@code awaitTerminationSeconds} wait. Deviating from any of these values would be
   *  an unrequested behaviour change to {@code DailyReminderScheduler},
   *  {@code WebhookDeliveryScheduler} and {@code InstagramTokenRefreshScheduler} — none of which
   *  this task touches. */
  @Bean(name = "taskScheduler", destroyMethod = "shutdown")
  public ThreadPoolTaskScheduler taskScheduler() {
    ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(1);
    scheduler.setThreadNamePrefix("scheduling-");
    return scheduler;
  }
}
