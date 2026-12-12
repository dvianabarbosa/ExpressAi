package com.expressai.domain.instagram;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/** What the model returns for one post: which artboard to use, in which palette, with what copy.
 *  It never returns markup — the artboard is ours. */
public record CreativeBrief(
    String templateKey,
    String palette,
    Map<String, String> fields,
    String caption,
    List<String> hashtags) {

  public CreativeBrief {
    fields = Map.copyOf(Objects.requireNonNull(fields, "fields"));
    hashtags = List.copyOf(hashtags == null ? List.of() : hashtags);
    caption = caption == null ? "" : caption;
  }

  /** The text actually published: the caption with the hashtags appended, which is what
   *  Instagram's 2200-character ceiling applies to. */
  public String publishedCaption() {
    if (hashtags.isEmpty()) {
      return caption;
    }
    String tags = String.join(" ", hashtags);
    return caption.isBlank() ? tags : caption + "\n\n" + tags;
  }
}
