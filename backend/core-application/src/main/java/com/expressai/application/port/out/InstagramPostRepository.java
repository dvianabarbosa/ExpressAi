package com.expressai.application.port.out;

import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Persistence port for Instagram Lab posts. */
public interface InstagramPostRepository {

  InstagramPost save(InstagramPost post);

  Optional<InstagramPost> findById(InstagramPostId id);

  /** A bot's posts, newest first — the Lab's list. */
  List<InstagramPost> findByBotId(BotId botId, int limit);

  /** A bot's most recently published posts, newest first. Feeds the anti-repetition signal in
   *  the brief and the grid preview's fallback. */
  List<InstagramPost> findRecentPublished(BotId botId, int limit);

  /** Scheduled posts whose time has arrived — the scheduler tick's work list. */
  List<InstagramPost> findDueScheduled(Instant now, int limit);

  /** Atomically moves one post from a publishable state (SCHEDULED, DRAFT or FAILED) to
   *  PUBLISHING. Returns {@code true} only for the caller that won the claim, so a second tick,
   *  a second browser tab or a retry after a crash cannot double-post. This is deliberately a
   *  single conditional UPDATE rather than a read-modify-write. */
  boolean claimForPublishing(InstagramPostId id);

  /** How many posts this bot has created since {@code since} — backs the daily generation cap. */
  int countCreatedSince(BotId botId, Instant since);

  /** How many posts this owner has created since {@code since}, across every bot it owns —
   *  backs the monthly generation quota, which is shared across an account's whole fleet. */
  int countCreatedByOwnerSince(UserId ownerId, Instant since);

  /** GENERATING posts started before {@code before} — a model call (or the render that followed
   *  it) that never came back to complete or fail the row, most likely because the process
   *  crashed mid-generation. Feeds a sweep that fails these back out so they stop looking live. */
  List<InstagramPost> findStuckGenerating(Instant before, int limit);

  void delete(InstagramPostId id);
}
