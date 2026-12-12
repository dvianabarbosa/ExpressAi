package com.expressai.external.system;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.IdGenerator;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class UuidIdGeneratorTest {

  @Test
  void newIdReturnsNonBlankString() {
    IdGenerator gen = new UuidIdGenerator();
    String id = gen.newId();
    assertThat(id).isNotBlank();
  }

  @Test
  void newIdYieldsDistinctValues() {
    IdGenerator gen = new UuidIdGenerator();
    Set<String> ids = new HashSet<>();
    for (int i = 0; i < 1000; i++) ids.add(gen.newId());
    assertThat(ids).hasSize(1000);
  }
}
