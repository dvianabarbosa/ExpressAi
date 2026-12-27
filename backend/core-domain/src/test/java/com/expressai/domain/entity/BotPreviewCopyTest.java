package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** A field added to {@link Bot} and forgotten in {@code previewCopy} would make the test chat
 *  answer differently from the real assistant, without any error. */
class BotPreviewCopyTest {

  @Test
  void everyMutableFieldIsCopied() throws Exception {
    String source = Files.readString(
        Path.of("src/main/java/com/expressai/domain/entity/Bot.java"));
    String copy = source.substring(source.indexOf("public Bot previewCopy()"),
        source.indexOf("public boolean isPreview()"));
    for (Field field : Bot.class.getDeclaredFields()) {
      if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
      if (copy.contains("new Bot(") && constructorArgument(copy, field.getName())) continue;
      assertThat(copy).as("previewCopy misses " + field.getName())
          .contains("copy." + field.getName());
    }
  }

  private static boolean constructorArgument(String copy, String name) {
    int start = copy.indexOf("new Bot(");
    String arguments = copy.substring(start + 8, copy.indexOf(')', start));
    return java.util.List.of(arguments.split(",\\s*")).contains(name);
  }

  @Test
  void changingTheCopyLeavesTheOriginalAlone() {
    Instant now = Instant.parse("2026-12-26T10:00:00Z");
    Bot live = Bot.create(BotId.of("b"), UserId.of("u"), "Ana", "Close at 8", now);
    Bot copy = live.previewCopy();
    copy.changePersonality("Close at 6", now);
    assertThat(live.personality()).isEqualTo("Close at 8");
    assertThat(live.isPreview()).isFalse();
    assertThat(copy.isPreview()).isTrue();
  }
}
