package com.expressai.application.port.out;

import com.expressai.domain.entity.DemoRequest;

public interface DemoRequestRepository {
  DemoRequest save(DemoRequest request);
}
