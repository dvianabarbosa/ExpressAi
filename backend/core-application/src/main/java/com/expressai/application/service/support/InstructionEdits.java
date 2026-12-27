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
      after = keepEdges(before, after);
      if (before.equals(after)) throw unchanged();
      matches.add(new Match(at, before, after));
    }
    matches.sort(Comparator.comparingInt(Match::start));
    // A blank append only adds invisible whitespace: alone it changes nothing, with edits it is noise.
    if (!append.isBlank()) {
      // A new rule starts on its own line unless the text already separates it.
      boolean joined = !body.isEmpty() && !Character.isWhitespace(body.charAt(body.length() - 1))
          && !Character.isWhitespace(append.charAt(0));
      matches.add(new Match(body.length(), "", joined ? "\n" + append : append));
    }
    var changes = new ArrayList<Map<String, String>>();
    var result = new StringBuilder();
    int cursor = 0;
    for (Match m : matches) {
      if (m.start() < cursor) {
        throw new IllegalArgumentException("Edits overlap. Combine them into one replacement.");
      }
      cursor = replace(body, result.append(body, cursor, m.start()), m);
      boolean removed = !m.before().isBlank() && m.after().isBlank();
      changes.add(Map.of("before", m.before(), "after", removed ? "" : m.after()));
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

  /** Removing words must not glue their neighbours together ("10€ / 5" into "105"). */
  private static int replace(String body, StringBuilder result, Match m) {
    int end = m.start() + m.before().length();
    boolean spaced = !m.before().equals(m.before().strip());
    if (m.after().isEmpty() && spaced && !result.isEmpty() && end < body.length()
        && !Character.isWhitespace(result.charAt(result.length() - 1))
        && !Character.isWhitespace(body.charAt(end))) {
      result.append(m.before().contains("\n") ? "\n" : " ");
    }
    result.append(m.after());
    return end;
  }

  /** The spacing around a passage is what separates it from its neighbours, and the owner cannot see
   *  it in a proposal. It never changes together with the words. */
  private static String keepEdges(String before, String after) {
    String core = before.strip();
    if (core.isEmpty() || core.equals(after.strip())) return after;
    int start = before.indexOf(core);
    String lead = before.substring(0, start);
    String trail = before.substring(start + core.length());
    if (!after.isBlank()) return lead + after.strip() + trail;
    if (lead.isEmpty() || trail.isEmpty()) return "";
    return (lead + trail).contains("\n") ? "\n" : " ";
  }

  /** The text just before a change, long enough to occur only once. "" is the very beginning. */
  private static String context(String body, List<String> passages, int index, String changed) {
    // Compared as the owner reads it: "Terms. Next" and "Terms.\nNext" look the same in a message.
    String read = asRead(body);
    String text = "";
    for (int i = index - 1; i >= 0; i--) {
      text = passages.get(i) + text;
      String full = asRead(text + changed);
      if (!text.isBlank() && read.indexOf(full) == read.lastIndexOf(full)) break;
    }
    return text.strip();
  }

  private static String asRead(String text) {
    return text.strip().replaceAll("\\s+", " ");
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
      String old = String.join("", before.subList(start, i));
      String next = String.join("", after.subList(from, j));
      // The same words can sit under two headings, so say where unless the old text is unique.
      changes.add(!old.isBlank() && asRead(body).indexOf(asRead(old)) == asRead(body).lastIndexOf(asRead(old))
          ? Map.of("before", old, "after", next)
          : Map.of("before", old, "after", next, "context", context(body, before, start, old)));
    }
    return new InstructionEdits(target, List.copyOf(changes));
  }
}
