package com.expressai.application.port.out;

import com.expressai.application.spend.UsageRecord;
import java.time.Instant;

/** Append-only ledger of paid calls ({@code usage_events}). The adapter resolves the account
 *  from {@code botId} in the same statement; a null bot is an unattributed call. */
public interface UsageEventRepository {

  void append(Instant occurredAt, String botId, UsageRecord usage, long costMicros);
}
