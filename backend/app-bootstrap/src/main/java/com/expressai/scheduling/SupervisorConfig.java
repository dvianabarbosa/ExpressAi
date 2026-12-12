package com.expressai.scheduling;

import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
public class SupervisorConfig {

  /** Single thread on purpose: proactive work must never compete with customer replies or the
   *  shared {@code taskScheduler}. AbortPolicy: what is rejected is tried again next tick. */
  @Bean(name = "supervisorExecutor", destroyMethod = "shutdown")
  public ThreadPoolTaskExecutor supervisorExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(1);
    executor.setMaxPoolSize(1);
    executor.setQueueCapacity(50);
    executor.setThreadNamePrefix("supervisor-");
    executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
    executor.setAwaitTerminationSeconds(10);
    return executor;
  }
}
