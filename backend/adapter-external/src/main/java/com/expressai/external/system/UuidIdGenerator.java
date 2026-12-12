package com.expressai.external.system;

import com.expressai.application.port.out.IdGenerator;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class UuidIdGenerator implements IdGenerator {

  @Override
  public String newId() {
    return UUID.randomUUID().toString();
  }
}
