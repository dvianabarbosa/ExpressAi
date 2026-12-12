package com.expressai.persistence;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

/** Shared Testcontainers Postgres setup. The container is reused across all integration tests
 *  in the module — Flyway runs once on Spring context startup.
 *
 *  <p>The container's lifecycle is deliberately managed by hand rather than via {@code
 *  @Testcontainers}/{@code @Container}: those annotations hand start/stop control to the JUnit
 *  extension on a per-class basis, and when two IT classes share a byte-identical {@code
 *  @DataJpaTest}/{@code @Import} configuration, the extension restarts this container on a new
 *  port for the second class while Spring's test-context cache keeps reusing a connection pool
 *  still bound to the old (now-dead) port — every query in that second class then fails with a
 *  30s connection-acquisition timeout. Starting the container once in a static initializer makes
 *  it a true JVM-wide singleton that nothing can restart mid-suite. Do not add a {@code stop()}
 *  or a shutdown hook here — Testcontainers' Ryuk sidecar reaps the container when the JVM exits,
 *  and an explicit stop would reintroduce the same kind of lifecycle race this works around. */
public abstract class AbstractPostgresIntegrationTest {

  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:16-alpine")
          // The module has 15+ IT classes; Spring's test-context cache keeps every distinct
          // @DataJpaTest configuration's ApplicationContext (and its own HikariCP pool, default
          // max 10) alive for the rest of the JVM's life once this container stopped being
          // restarted between classes. That comfortably exceeds Postgres's default
          // max_connections=100 ("sorry, too many clients already"), so it's raised here.
          .withCommand("postgres", "-c", "max_connections=300");

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void registerProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    registry.add("spring.flyway.enabled", () -> "true");
    // Hikari's minimumIdle otherwise defaults to maximumPoolSize (10): with 15+ cached
    // ApplicationContexts each holding their own pool alive for the JVM's life, that's 10 idle
    // connections per context even when nothing is running. Pin idle to 1 so a quiet context costs
    // one connection instead of ten; MediaBurstClaimIT's 8-thread race can still burst this same
    // pool up to maximumPoolSize (10) under load. max_connections=300 above stays as headroom.
    registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
  }
}
