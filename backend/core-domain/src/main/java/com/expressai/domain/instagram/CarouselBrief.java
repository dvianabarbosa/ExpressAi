package com.expressai.domain.instagram;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/** What the model returns for a carousel: one palette for the whole deck, and per-slide copy.
 *  Like {@link CreativeBrief}, it never carries markup — the artboards are ours. */
public record CarouselBrief(
    String palette, List<SlideCopy> slides, String caption, List<String> hashtags) {

  public record SlideCopy(String templateKey, Map<String, String> fields) {
    public SlideCopy {
      fields = Map.copyOf(Objects.requireNonNull(fields, "fields"));
    }
  }

  public CarouselBrief {
    slides = List.copyOf(Objects.requireNonNull(slides, "slides"));
    hashtags = List.copyOf(hashtags == null ? List.of() : hashtags);
    caption = caption == null ? "" : caption;
  }

  /** The text actually published, mirroring {@link CreativeBrief#publishedCaption()}. */
  public String publishedCaption() {
    if (hashtags.isEmpty()) {
      return caption;
    }
    String tags = String.join(" ", hashtags);
    return caption.isBlank() ? tags : caption + "\n\n" + tags;
  }
}
