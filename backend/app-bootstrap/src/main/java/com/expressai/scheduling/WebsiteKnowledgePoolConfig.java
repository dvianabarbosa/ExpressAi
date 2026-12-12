package com.expressai.scheduling;

import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** Where website briefs are fetched. Single thread on purpose: a fetch happens once per
 *  website change, and serialising them bounds Anthropic spend to one brief at a time. Off the
 *  shared {@code taskScheduler}, which is single-threaded and carries the reminder, alert and
 *  Instagram ticks — a two-minute fetch there would stall all of them.
 *
 *  <p>Rejection is {@link ThreadPoolExecutor.AbortPolicy}, never {@code CallerRunsPolicy}: the
 *  caller here is either a request thread or the shared {@code taskScheduler}, and a two-minute
 *  fetch inline on either is exactly what this pool exists to prevent. A rejected submit costs
 *  nothing — the row stays PENDING and the one-minute stale tick re-submits it. */
@Configuration
public class WebsiteKnowledgePoolConfig {

  @Bean(name = "websiteKnowledgeExecutor", destroyMethod = "shutdown")
  public ThreadPoolTaskExecutor websiteKnowledgeExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(1);
    executor.setMaxPoolSize(1);
    executor.setQueueCapacity(50);
    executor.setThreadNamePrefix("website-brief-");
    executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
    executor.setWaitForTasksToCompleteOnShutdown(true);
    executor.setAwaitTerminationSeconds(30);
    return executor;
  }
}
