package com.expressai.application.spend;

import java.util.Optional;

/** The bot the current thread is spending money for. Gateways cannot know it — their requests
 *  carry no bot id — so the use case that owns a unit of work opens a scope around it:
 *
 *  <pre>{@code try (var s = SpendAttribution.forBot(botId)) { … } }</pre>
 *
 *  <p>Scopes nest: closing one restores whatever was current before it. A paid call made outside
 *  any scope is still metered, with a null bot, and surfaces as "unattributed" on the admin page —
 *  a missed entry point shows up instead of being free. The value lives on the calling thread, so
 *  a scope must be opened INSIDE an executor task, not around the submit. */
public final class SpendAttribution {

  private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

  private SpendAttribution() {}

  /** Attributes every paid call on this thread to {@code botId} until the scope closes. A null
   *  id opens a scope that clears attribution (and still restores the outer one on close). */
  public static Scope forBot(String botId) {
    String previous = CURRENT.get();
    set(botId);
    return new Scope(previous);
  }

  public static Optional<String> currentBotId() {
    return Optional.ofNullable(CURRENT.get());
  }

  private static void set(String botId) {
    if (botId == null) {
      CURRENT.remove();
    } else {
      CURRENT.set(botId);
    }
  }

  /** Restores the attribution that was current when the scope opened. */
  public static final class Scope implements AutoCloseable {
    private final String previous;
    private boolean closed;

    private Scope(String previous) {
      this.previous = previous;
    }

    @Override
    public void close() {
      if (closed) {
        return;
      }
      closed = true;
      set(previous);
    }
  }
}
