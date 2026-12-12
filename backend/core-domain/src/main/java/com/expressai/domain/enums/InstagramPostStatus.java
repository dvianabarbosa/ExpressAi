package com.expressai.domain.enums;

/** Lifecycle of a Lab post.
 *
 *  <p>{@link #PUBLISHING} exists so the claim that moves a due post out of {@link #SCHEDULED}
 *  is a single conditional write: a second scheduler tick (or a retry) finds the row already
 *  claimed and does nothing, which is what stops a crash mid-publish from double-posting. */
public enum InstagramPostStatus {
  DRAFT,
  SCHEDULED,
  PUBLISHING,
  PUBLISHED,
  FAILED,
  GENERATING
}
