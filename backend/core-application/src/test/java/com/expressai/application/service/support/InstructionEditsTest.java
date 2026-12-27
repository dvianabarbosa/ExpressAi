package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class InstructionEditsTest {
  private Map<String, String> edit(String before, String after) {
    return Map.of("old_text", before, "new_text", after);
  }

  @Test
  void matchesOnlyTheOriginalAndUsesLiteralStrings() {
    var draft = InstructionEdits.apply("a.b  end", Map.of(
        "edits", List.of(edit("end", "$1\\"), edit("a.b", "end")), "append", "\nDone"));
    assertThat(draft.result()).isEqualTo("end  $1\\\nDone");
    assertThat(draft.changes()).containsExactly(
        Map.of("before", "a.b", "after", "end"), Map.of("before", "end", "after", "$1\\"),
        Map.of("before", "", "after", "\nDone"));
    assertThat(InstructionEdits.hash("abc"))
        .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
  }

  @Test
  void rejectsMissingRepeatedOverlappingAndIneffectiveEdits() {
    reject("abc", "not found", edit("a.c", "new"));
    reject("abc abc", "more than once", edit("abc", "new"));
    reject("aaa", "more than once", edit("aa", "new"));
    reject("abc", "overlap", edit("ab", "1"), edit("bc", "2"));
    reject("abc", "unchanged", edit("a", "a"), edit("b", "2"));
    reject("abc", "unchanged", edit("ab", "a"), edit("c", "bc"));
    reject("abc", "blank", edit("abc", " "));
    reject("abc", "old_text", edit("", "append"));
    reject("abc", "unchanged");
  }

  private void reject(String body, String reason, Object... edits) {
    assertThatThrownBy(() -> InstructionEdits.apply(body, Map.of("edits", List.of(edits))))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(reason);
  }

  @Test
  void allowsTwentyThousandOrStrictShortening() {
    String longBody = "a".repeat(20_001);
    reject(longBody, "20,000", edit(longBody, "b".repeat(20_001)));
    reject("p", "20,000", edit("p", longBody));
    assertThat(InstructionEdits.apply(longBody + "!", Map.of("edits", List.of(edit("!", ""))))
        .result()).isEqualTo(longBody);
    assertThat(InstructionEdits.apply("a", Map.of("append", "b".repeat(19_998))).result())
        .hasSize(20_000);
  }

  @Test
  void aBlankAppendIsRefusedAloneAndIgnoredWithEdits() {
    assertThatThrownBy(() -> InstructionEdits.apply("abc", Map.of("append", " \n")))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("unchanged");
    var draft = InstructionEdits.apply("abc", Map.of(
        "edits", List.of(edit("b", "x")), "append", "  "));
    assertThat(draft.result()).isEqualTo("axc");
    assertThat(draft.changes()).containsExactly(Map.of("before", "b", "after", "x"));
  }

  @Test
  void restoreSkipsUnchangedPassagesAndKeepsTheExactTargetEvenForLegacyLongText() {
    String tail = "\n" + "z".repeat(25_000);
    var draft = InstructionEdits.restore("first\nnew\nkeep this\nsecond" + tail,
        "first\nold\nkeep this\nlast" + tail);
    assertThat(draft.result()).isEqualTo("first\nold\nkeep this\nlast" + tail);
    assertThat(draft.changes()).containsExactly(Map.of("before", "new\n", "after", "old\n"),
        Map.of("before", "second\n", "after", "last\n"));
  }

  @Test
  void restoreShowsWholeSentencesTheOwnerCanJudge() {
    assertThat(InstructionEdits.restore(
        "Be kind. On Fridays we close at 6. Ask for a name.",
        "Be kind. On Fridays we close at 8. Ask for a name.").changes())
        .containsExactly(Map.of("before", "On Fridays we close at 6. ",
            "after", "On Fridays we close at 8. "));
  }

  /** Whatever the two texts, the passages shown must account for every difference. */
  @Test
  void restoredPassagesRebuildTheTarget() {
    var random = new java.util.Random(7);
    String[] parts = {"a", "b", ".", "! ", "\n", "\r\n", " ", "?", "é", "10.30", "\n\n"};
    for (int n = 0; n < 3_000; n++) {
      String body = random(random, parts);
      String target = random(random, parts);
      if (body.equals(target)) continue;
      var changes = InstructionEdits.restore(body, target).changes();
      assertThat(changes).isNotEmpty();
      assertThat(rebuilds(body, target, changes, 0)).as(body + " -> " + target).isTrue();
    }
  }

  private static String random(java.util.Random random, String[] parts) {
    var out = new StringBuilder();
    for (int i = random.nextInt(9); i >= 0; i--) out.append(parts[random.nextInt(parts.length)]);
    return out.toString();
  }

  /** True when both texts are equal once the changed passages are taken out, in order. */
  private static boolean rebuilds(String body, String target, List<Map<String, String>> changes,
      int at) {
    if (at == changes.size()) return body.equals(target);
    String before = changes.get(at).get("before");
    String after = changes.get(at).get("after");
    for (int same = 0; same <= Math.min(body.length(), target.length()); same++) {
      if (body.startsWith(before, same) && target.startsWith(after, same)
          && rebuilds(body.substring(same + before.length()),
              target.substring(same + after.length()), changes, at + 1)) return true;
      if (same == body.length() || same == target.length()
          || body.charAt(same) != target.charAt(same)) return false;
    }
    return false;
  }

  @Test
  void wordsNeverTakeTheirInvisibleSeparatorWithThem() {
    assertThat(InstructionEdits.apply("Closed Friday\nBe kind", Map.of("edits", List.of(
        Map.of("old_text", "Closed Friday\n", "new_text", "Closed Saturday")))).result())
        .isEqualTo("Closed Saturday\nBe kind");
    assertThat(InstructionEdits.apply("One\nTwo\nThree", Map.of("edits", List.of(
        Map.of("old_text", "\nTwo\n", "new_text", "")))).result()).isEqualTo("One\nThree");
  }

  @Test
  void restoringTheSameWordsUnderDifferentHeadingsSaysWhere() {
    String body = "New customers:\nBe kind.\nRegulars:\nBe kind.\n";
    var first = InstructionEdits.restore(body,
        "New customers:\nBe kind.\nFree delivery.\nRegulars:\nBe kind.\n").changes();
    var second = InstructionEdits.restore(body,
        "New customers:\nBe kind.\nRegulars:\nBe kind.\nFree delivery.\n").changes();
    assertThat(first).hasSize(1);
    assertThat(first).isNotEqualTo(second);
    assertThat(first.getFirst().get("context")).contains("New customers:");
    assertThat(second.getFirst().get("context")).contains("Regulars:");
  }

  @Test
  void removingOrAddingWordsNeverJoinsTheirNeighbours() {
    assertThat(InstructionEdits.apply("Price: 10€\n5 per order", Map.of("edits", List.of(
        Map.of("old_text", "€\n", "new_text", "")))).result()).isEqualTo("Price: 10\n5 per order");
    assertThat(InstructionEdits.apply("Be kind.", Map.of("append", "Ask for a name.")).result())
        .isEqualTo("Be kind.\nAsk for a name.");
  }

  @Test
  void contextIsUniqueAsTheOwnerReadsIt() {
    String body = "VIP:\nTerms. Next.\nRetail:\nTerms.\nNext.\n";
    assertThat(InstructionEdits.restore(body, body.replace("Terms. ", "Terms. Free delivery.\n"))
        .changes().getFirst().get("context")).contains("VIP:");
    assertThat(InstructionEdits.restore(body, body.replace("Terms.\n", "Terms.\nFree delivery.\n"))
        .changes().getFirst().get("context")).contains("Retail:");
  }
}
