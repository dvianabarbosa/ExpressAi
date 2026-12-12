package com.expressai.application.service;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import java.util.Collection;

/** Computes the storage key <em>suffix</em> for the next image(s) of a Lab post — shared by the
 *  re-render path ({@link EditInstagramPostService}) and the owner-upload path
 *  ({@link ReplaceInstagramPostImageService}) so the two can never drift into different
 *  namespaces or counter schemes.
 *
 *  <p>The suffix is rebuilt from {@code botId}/{@code postId} rather than string-edited out of
 *  the stored key, and only the trailing counter is read off that key. The stored key already
 *  carries the adapter's configured prefix (production runs {@code S3_KEY_PREFIX=dailymenu/}),
 *  so handing it back as a suffix would have the adapter prepend that prefix a second time and
 *  walk every replacement one directory deeper — {@code dailymenu/dailymenu/instagram-lab/…} —
 *  out of the namespace any lifecycle rule or cost attribution is keyed on. */
final class InstagramImageKeys {

  private InstagramImageKeys() {}

  /** The key suffix for one slide of a Lab post ({@code slideNumber} is 1-based). */
  static String slideKeySuffix(BotId botId, InstagramPostId postId, int slideNumber, int generation) {
    return "instagram-lab/" + botId.value() + "/" + postId.value()
        + "-s" + slideNumber + "-" + generation + ".jpg";
  }

  /** The key suffix for one slide's <em>source photo</em> — the Gemini-generated illustration or
   *  the owner's own upload the artboard was rendered from ({@code slideNumber} is 1-based).
   *
   *  <p>The {@code -p} marker keeps photos in the same namespace as the renders they belong to
   *  while staying trivially distinguishable from them ({@code -s}), and the extension is a
   *  parameter because a photo is whatever the image model or the owner handed us — PNG or JPEG —
   *  unlike a render, which is always the JPEG Instagram demands. {@link #nextGeneration} reads
   *  the trailing counter off both shapes identically, so a post's photo and slide keys can share
   *  one generation counter. */
  static String photoKeySuffix(
      BotId botId, InstagramPostId postId, int slideNumber, int generation, String extension) {
    return "instagram-lab/" + botId.value() + "/" + postId.value()
        + "-p" + slideNumber + "-" + generation + "." + extension;
  }

  /** The next render generation for a post: one more than the highest counter any current slide
   *  key carries. Every key rendered in one edit shares the generation, so a fresh render can
   *  never collide with a key an already-issued presigned URL points at — including keys from a
   *  slide that sat at this index before a reorder. */
  static int nextGeneration(Collection<String> currentKeys) {
    int max = 0;
    for (String key : currentKeys) {
      max = Math.max(max, counterOf(key));
    }
    return max + 1;
  }

  /** Reads the trailing {@code -{n}} counter off a stored image key (extension included),
   *  whether it carries the old {@code -{n}.jpg} shape or the new {@code -s{i}-{n}.jpg} one. */
  private static int counterOf(String currentKey) {
    int dot = currentKey.lastIndexOf('.');
    String base = dot >= 0 ? currentKey.substring(0, dot) : currentKey;
    int dash = base.lastIndexOf('-');
    if (dash < 0) {
      throw new IllegalStateException("Instagram post image key has no counter suffix: " + currentKey);
    }
    try {
      return Integer.parseInt(base.substring(dash + 1));
    } catch (NumberFormatException ex) {
      throw new IllegalStateException(
          "Instagram post image key has a non-numeric counter suffix: " + currentKey, ex);
    }
  }
}
