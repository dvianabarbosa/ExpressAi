package com.expressai.persistence.demorequest;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.DemoRequestRepository;
import com.expressai.domain.entity.DemoRequest;
import com.expressai.domain.valuetype.Email;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import(DemoRequestRepositoryAdapter.class)
class DemoRequestRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-04-28T10:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired DemoRequestRepository demoRequests;
  @PersistenceContext EntityManager em;

  @Test
  void persistsDemoRequestWithMessage() {
    DemoRequest request = DemoRequest.submit(
        "dr_1", "Alice Lead", Email.of("alice@startup.com"), "Interested in pilot", T0);

    demoRequests.save(request);
    em.flush();
    em.clear();

    DemoRequestJpaEntity row = em.find(DemoRequestJpaEntity.class, "dr_1");
    assertThat(row).isNotNull();
    assertThat(row.getName()).isEqualTo("Alice Lead");
    assertThat(row.getEmail()).isEqualTo("alice@startup.com");
    assertThat(row.getMessage()).isEqualTo("Interested in pilot");
    assertThat(row.getCreatedAt()).isEqualTo(T0);
  }

  @Test
  void persistsDemoRequestWithoutMessage() {
    DemoRequest request = DemoRequest.submit(
        "dr_2", "Bob Lead", Email.of("bob@startup.com"), null, T0);

    demoRequests.save(request);
    em.flush();
    em.clear();

    DemoRequestJpaEntity row = em.find(DemoRequestJpaEntity.class, "dr_2");
    assertThat(row).isNotNull();
    assertThat(row.getMessage()).isNull();
  }
}
