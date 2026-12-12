package com.expressai.scheduling;

import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** The pool one Instagram Lab generation runs on, off the owner's request thread.
 *
 *  <p>Declared as its own bean rather than reusing {@code burstTurnExecutor}: a generation takes
 *  tens of seconds (a creative model call, an image-model call per illustrated slide, a Chromium
 *  render per slide), and queueing that behind — or in front of — a customer's WhatsApp reply is
 *  the wrong trade in both directions.
 *
 *  <p><b>Single-threaded, on purpose.</b> The renderer is one Chromium in the web container and
 *  serialises its work anyway, so a second generation thread would buy queueing inside Chromium
 *  rather than throughput. One at a time also bounds the rate at which this platform can spend
 *  money at the image model: the per-owner monthly quota caps the total, and this caps the burst.
 *
 *  <p><b>{@code CallerRunsPolicy} is deliberate backpressure.</b> With 20 generations already
 *  queued, the request thread that submitted the 21st runs it itself — that owner's Generate
 *  request blocks for the length of a whole generation instead of returning a row that would sit
 *  {@code GENERATING} for many minutes behind the queue. That is a bad minute for one owner and
 *  the correct answer for the platform; the alternative ({@code AbortPolicy}) is a 500 on a click
 *  that already charged the owner's quota. If this policy is ever hit in practice it is a signal
 *  to add capacity, not to grow the queue.
 *
 *  <p>Shutdown deliberately does <em>not</em> drain: {@code waitForTasksToCompleteOnShutdown}
 *  stays false (the default), so a deploy is not held up for the minutes a full queue of image
 *  generations would take. The queued and interrupted rows stay {@code GENERATING} and the
 *  stuck-row sweeper fails them out, which is exactly the case that mechanism exists for. */
@Configuration
public class InstagramGenerationPoolConfig {

  /** The queue depth. Twenty is the same order as one bot's daily generation cap: deep enough
   *  that a normal day never touches the rejection policy, shallow enough that a runaway client
   *  cannot park an hour of work in memory. */
  private static final int QUEUE_CAPACITY = 20;

  @Bean(name = "instagramGenerationExecutor", destroyMethod = "shutdown")
  public ThreadPoolTaskExecutor instagramGenerationExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(1);
    executor.setMaxPoolSize(1);
    executor.setQueueCapacity(QUEUE_CAPACITY);
    executor.setThreadNamePrefix("ig-generate-");
    executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
    executor.setAwaitTerminationSeconds(10);
    return executor;
  }
}
