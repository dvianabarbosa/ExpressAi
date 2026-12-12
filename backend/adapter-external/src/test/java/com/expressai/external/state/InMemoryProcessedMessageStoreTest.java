package com.expressai.external.state;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class InMemoryProcessedMessageStoreTest {

  @Test
  void firstSightingReturnsTrue() {
    InMemoryProcessedMessageStore store = new InMemoryProcessedMessageStore(100);
    assertThat(store.recordIfAbsent("msg-1")).isTrue();
  }

  @Test
  void duplicateSightingReturnsFalse() {
    InMemoryProcessedMessageStore store = new InMemoryProcessedMessageStore(100);
    store.recordIfAbsent("msg-1");
    assertThat(store.recordIfAbsent("msg-1")).isFalse();
  }

  @Test
  void evictsOldestEntriesPastCapacity() {
    InMemoryProcessedMessageStore store = new InMemoryProcessedMessageStore(3);
    store.recordIfAbsent("msg-1");
    store.recordIfAbsent("msg-2");
    store.recordIfAbsent("msg-3");
    store.recordIfAbsent("msg-4");

    assertThat(store.recordIfAbsent("msg-1")).isTrue();
    assertThat(store.recordIfAbsent("msg-4")).isFalse();
  }
}
