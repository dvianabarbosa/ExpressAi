package com.expressai.application.port.out;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;

/** Join the caller's bot transaction. Missing and out-of-scope targets both fail closed. */
public interface DashboardLocks {
  enum Target { POST, ORDER, NOTE, SCHEDULE, CAMPAIGN, ASSET, KEY, INTEGRATION }

  String version(BotId bot, Target target, String id);
  void lockOwner(UserId owner);
  boolean exclusiveCatalog(BotId bot, String catalogId);
}
