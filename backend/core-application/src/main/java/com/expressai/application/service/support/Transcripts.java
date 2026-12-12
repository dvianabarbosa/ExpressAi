package com.expressai.application.service.support;

import com.expressai.domain.entity.Message;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** How a customer thread is rendered for a model: one line per message, oldest first, trimmed
 *  from the oldest end. Shared by {@code read_conversation} and the reading sub-agent. */
public final class Transcripts {

  private Transcripts() {}

  /** @param text the rendered lines
   *  @param omitted older messages were left out
   *  @param truncated a single oversized message was cut */
  public record Rendered(String text, boolean omitted, boolean truncated) {}

  public static Rendered render(List<Message> messages, ZoneId zone, int maxCodePoints) {
    List<String> lines = new ArrayList<>(messages.size());
    for (Message m : messages) {
      String who = switch (m.role()) {
        case USER -> "customer";
        case ASSISTANT -> m.manualReply() ? "owner" : "bot";
        case OWNER -> "owner";
      };
      // The customer's own text is DATA rendered inside our wrapper: a message containing a
      // literal closing tag would otherwise close it early and let anything that follows read as
      // trusted content again. Matched case-insensitively — "</CUSTOMER_TRANSCRIPT>" closes an
      // XML-ish tag just as well.
      lines.add(OwnerAgentToolkit.TRANSCRIPT_STAMP.withZone(zone).format(m.createdAt()) + ' '
          + who + ": "
          + m.content().replace('\n', ' ')
              .replaceAll("(?i)customer_transcript", "customer-transcript"));
    }
    // Drop whole messages from the OLDEST end until the body fits: cutting the tail would throw
    // away exactly the recent exchange being asked about.
    int from = 0;
    while (from < lines.size() - 1 && length(join(lines, from)) > maxCodePoints) {
      from++;
    }
    String text = join(lines, from);
    // Last resort for a single oversized message, code-point aware so the cut can never split a
    // surrogate pair.
    boolean truncated = length(text) > maxCodePoints;
    if (truncated) {
      text = text.substring(0, text.offsetByCodePoints(0, maxCodePoints));
    }
    return new Rendered(text, from > 0, truncated);
  }

  private static String join(List<String> lines, int from) {
    return String.join("\n", lines.subList(from, lines.size()));
  }

  private static int length(String text) {
    return text.codePointCount(0, text.length());
  }
}
