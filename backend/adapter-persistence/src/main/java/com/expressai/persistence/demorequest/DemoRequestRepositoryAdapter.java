package com.expressai.persistence.demorequest;

import com.expressai.application.port.out.DemoRequestRepository;
import com.expressai.domain.entity.DemoRequest;
import org.springframework.stereotype.Repository;

@Repository
public class DemoRequestRepositoryAdapter implements DemoRequestRepository {

  private final JpaDemoRequestRepository jpa;

  public DemoRequestRepositoryAdapter(JpaDemoRequestRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public DemoRequest save(DemoRequest request) {
    jpa.save(new DemoRequestJpaEntity(
        request.id(),
        request.name(),
        request.email().value(),
        request.message().orElse(null),
        request.createdAt()));
    return request;
  }
}
