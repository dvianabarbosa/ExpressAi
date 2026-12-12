package com.expressai.scheduling;

import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** Where Meta voicemail is provisioned (TTS, media upload, settings POST). Single thread on
 *  purpose: it happens once per voice enablement or greeting change, and serialising the runs
 *  bounds OpenAI spend to one announcement at a time. Off the shared {@code taskScheduler}, which
 *  is single-threaded and carries the reminder, alert and Instagram ticks.
 *
 *  <p>Rejection is {@link ThreadPoolExecutor.AbortPolicy}, never {@code CallerRunsPolicy}: the
 *  caller is a request thread (the settings save) or the shared scheduler, and three network calls
 *  inline on either is exactly what this pool exists to prevent. A rejected submit costs nothing —
 *  the row stays PENDING and the one-minute stale tick re-submits it. Mirrors
 *  {@link WebsiteKnowledgePoolConfig}. */
@Configuration
public class VoicemailProvisioningPoolConfig {

  @Bean(name = "voicemailProvisioningExecutor", destroyMethod = "shutdown")
  public ThreadPoolTaskExecutor voicemailProvisioningExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(1);
    executor.setMaxPoolSize(1);
    executor.setQueueCapacity(50);
    executor.setThreadNamePrefix("voicemail-");
    executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
    executor.setWaitForTasksToCompleteOnShutdown(true);
    executor.setAwaitTerminationSeconds(30);
    return executor;
  }
}
