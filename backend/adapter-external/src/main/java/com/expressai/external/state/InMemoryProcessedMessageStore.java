package com.expressai.external.state;

import com.expressai.application.port.out.ProcessedMessageStore;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Bounded LRU set of message IDs. Single-instance only; replace with Redis (SETNX + TTL)
 *  when scaling out to avoid double-processing across replicas. */
@Component
public class InMemoryProcessedMessageStore implements ProcessedMessageStore {

  private final Set<String> seen;

  public InMemoryProcessedMessageStore(
      @Value("${expressai.processed-messages.capacity:10000}") int capacity) {
    Map<String, Boolean> backing = new LinkedHashMap<>(capacity, 0.75f, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
        return size() > capacity;
      }
    };
    this.seen = Collections.synchronizedSet(Collections.newSetFromMap(backing));
  }

  @Override
  public boolean recordIfAbsent(String messageId) {
    return seen.add(messageId);
  }
}
