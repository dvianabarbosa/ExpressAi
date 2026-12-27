package com.expressai.application.service.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/** Only the server constructs the proposed full text. Offsets always refer to the original. */
public record InstructionEdits(String result, List<Map<String, String>> changes) {
  private record Match(int start, String before, String after) {}

  public static String hash(String body) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
          .digest(body.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  public static InstructionEdits apply(String body, Map<String, Object> args) {
    if (!(args.getOrDefault("edits", List.of()) instanceof List<?> edits)
        || !(args.getOrDefault("append", "") instanceof String append)) {
      throw new IllegalArgumentException("Supply an edits array or a string to append.");
    }
    List<Match> matches = new ArrayList<>();
    for (Object edit : edits) {
      if (!(edit instanceof Map<?, ?> pair) || !(pair.get("old_text") instanceof String before)
          || before.isEmpty() || !(pair.get("new_text") instanceof String after)) {
        throw new IllegalArgumentException("Supply nonempty old_text and literal new_text for each edit.");
      }
      int at = body.indexOf(before);
      if (at < 0) {
        throw new IllegalArgumentException("old_text not found. Read again and copy it exactly.");
      }
      if (body.indexOf(before, at + 1) >= 0) {
        throw new IllegalArgumentException("old_text occurs more than once. Include more context.");
      }
      if (before.equals(after)) throw unchanged();
      matches.add(new Match(at, before, after));
    }
    matches.sort(Comparator.comparingInt(Match::start));
    if (!append.isEmpty()) matches.add(new Match(body.length(), "", append));
    var changes = new ArrayList<Map<String, String>>();
    var result = new StringBuilder();
    int cursor = 0;
    for (Match m : matches) {
      if (m.start() < cursor) {
        throw new IllegalArgumentException("Edits overlap. Combine them into one replacement.");
      }
      result.append(body, cursor, m.start()).append(m.after());
      changes.add(Map.of("before", m.before(), "after", m.after()));
      cursor = m.start() + m.before().length();
    }
    String next = result.append(body, cursor, body.length()).toString();
    if (next.equals(body)) throw unchanged();
    if (next.isBlank() || next.indexOf('\0') >= 0) {
      throw new IllegalArgumentException("Keep non-blank instructions without NUL characters.");
    }
    int length = next.codePointCount(0, next.length());
    if (length > 20_000 && length >= body.codePointCount(0, body.length())) {
      throw new IllegalArgumentException("Shorten the instructions or keep them within 20,000 characters.");
    }
    return new InstructionEdits(next, List.copyOf(changes));
  }

  private static IllegalArgumentException unchanged() {
    return new IllegalArgumentException("Text unchanged. Remove redundant edits or choose a different passage.");
  }

  // Whole sentences or lines, each with its own ending: a lone changed word tells the owner
  // nothing on a phone. The chunks always join back into the exact text.
  private static final Pattern PASSAGES =
      Pattern.compile("[^.!?\\r\\n]*(?:[.!?]+\\h*\\R?|\\R|\\z)");

  private static List<String> passages(String text) {
    return PASSAGES.matcher(text).results().map(MatchResult::group)
        .filter(passage -> !passage.isEmpty()).toList();
  }

  /** Restoring can recover any historical length. Walk to the next shared passage from each
   *  mismatch, avoiding a quadratic diff table on unbounded dashboard text. */
  public static InstructionEdits restore(String body, String target) {
    if (body.equals(target)) throw unchanged();
    var before = passages(body);
    var after = passages(target);
    int end = before.size();
    int stop = after.size();
    while (end > 0 && stop > 0 && before.get(end - 1).equals(after.get(stop - 1))) {
      end--;
      stop--;
    }
    var changes = new ArrayList<Map<String, String>>();
    int i = 0;
    int j = 0;
    while (i < end || j < stop) {
      if (i < end && j < stop && before.get(i).equals(after.get(j))) {
        i++;
        j++;
        continue;
      }
      int start = i;
      int from = j;
      Map<String, Integer> left = new HashMap<>();
      Map<String, Integer> right = new HashMap<>();
      while (i < end || j < stop) {
        if (i < end) {
          String token = before.get(i);
          if (right.containsKey(token)) {
            j = right.get(token);
            break;
          }
          if (!token.isBlank()) left.putIfAbsent(token, i);
          i++;
        }
        if (j < stop) {
          String token = after.get(j);
          if (left.containsKey(token)) {
            i = left.get(token);
            break;
          }
          if (!token.isBlank()) right.putIfAbsent(token, j);
          j++;
        }
      }
      changes.add(Map.of("before", String.join("", before.subList(start, i)),
          "after", String.join("", after.subList(from, j))));
    }
    return new InstructionEdits(target, List.copyOf(changes));
  }
}
