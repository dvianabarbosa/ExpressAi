package com.expressai.scheduling;

import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** Where owner background tasks run (spec 2026-09-09-owner-background-tasks-design). */
@Configuration
public class OwnerTaskPoolConfig {

  private static final int QUEUE_CAPACITY = 20;

  /** Single thread on purpose: a task is up to 13 model calls with web search; one at a time
   *  bounds spend and keeps the shared {@code taskScheduler} and the burst pools untouched.
   *  AbortPolicy: a rejected submit leaves the row QUEUED and {@link OwnerTaskScheduler}
   *  re-submits it within a minute — never CallerRuns, which would block an owner's WhatsApp
   *  turn for minutes. Does not drain on shutdown: an interrupted row goes stale and the sweep
   *  fails it out, which is the honest outcome. */
  @Bean(name = "ownerTaskExecutor", destroyMethod = "shutdown")
  public ThreadPoolTaskExecutor ownerTaskExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(1);
    executor.setMaxPoolSize(1);
    executor.setQueueCapacity(QUEUE_CAPACITY);
    executor.setThreadNamePrefix("owner-task-");
    executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
    executor.setAwaitTerminationSeconds(10);
    return executor;
  }
}
