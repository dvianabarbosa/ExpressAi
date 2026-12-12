package com.expressai.domain.id;

/** Identity of one {@link com.expressai.domain.entity.InstagramPost}. Mirrors the other id
 *  value types: an opaque string so the persistence adapter can keep VARCHAR primary keys. */
public record InstagramPostId(String value) {

  public InstagramPostId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("instagram post id must not be blank");
    }
  }

  public static InstagramPostId of(String value) {
    return new InstagramPostId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
