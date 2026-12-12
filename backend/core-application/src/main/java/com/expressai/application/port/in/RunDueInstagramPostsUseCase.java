package com.expressai.application.port.in;

/** Fires every {@code SCHEDULED} Instagram Lab post whose time has arrived, then sweeps
 *  {@code GENERATING} rows stuck past a timeout. Driven by a one-minute cron tick ({@code
 *  InstagramLabScheduler}); each due post is claimed with a single conditional update before it
 *  is published, so a second tick — or a retry after a crash — cannot double-post the same
 *  creative. */
public interface RunDueInstagramPostsUseCase {

  Result run();

  /** {@code timedOut} counts {@code GENERATING} rows the sweeper failed out this tick — a
   *  separate pool from {@code considered}/{@code published}/{@code failed}, which describe only
   *  the due-post publishing loop. */
  record Result(int considered, int published, int failed, int timedOut) {}
}
