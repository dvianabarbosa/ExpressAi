package com.expressai;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class DotenvEnvironmentPostProcessorTest {

  private Path tempDir;
  private Path envFile;

  @BeforeEach
  void setUp() throws IOException {
    tempDir = Files.createTempDirectory("dotenv-test");
    envFile = tempDir.resolve(".env");
  }

  @AfterEach
  void tearDown() throws IOException {
    if (tempDir != null && Files.exists(tempDir)) {
      try (var stream = Files.walk(tempDir)) {
        stream.sorted((a, b) -> b.toString().compareTo(a.toString()))
            .forEach(p -> {
              try { Files.deleteIfExists(p); } catch (IOException ignored) {}
            });
      }
    }
  }

  @Test
  void exposesKeysFromDotenvFile() throws IOException {
    Files.writeString(
        envFile,
        """
        # comment
        AWS_ACCESS_KEY_ID=abc123
        AWS_SECRET_ACCESS_KEY="secret with spaces"

        S3_BUCKET_NAME='quoted'
        """);
    MockEnvironment env = new MockEnvironment();

    DotenvEnvironmentPostProcessor.apply(env, envFile);

    assertThat(env.getProperty("AWS_ACCESS_KEY_ID")).isEqualTo("abc123");
    assertThat(env.getProperty("AWS_SECRET_ACCESS_KEY")).isEqualTo("secret with spaces");
    assertThat(env.getProperty("S3_BUCKET_NAME")).isEqualTo("quoted");
  }

  @Test
  void doesNotOverrideExistingProperties() throws IOException {
    Files.writeString(envFile, "AWS_ACCESS_KEY_ID=from-dotenv\n");
    MockEnvironment env = new MockEnvironment().withProperty("AWS_ACCESS_KEY_ID", "from-shell");

    DotenvEnvironmentPostProcessor.apply(env, envFile);

    assertThat(env.getProperty("AWS_ACCESS_KEY_ID")).isEqualTo("from-shell");
  }

  @Test
  void doesNotFailWhenFileMissing() {
    MockEnvironment env = new MockEnvironment();

    DotenvEnvironmentPostProcessor.apply(env, tempDir.resolve("missing.env"));

    assertThat(env.getProperty("ANYTHING")).isNull();
  }

  @Test
  void ignoresMalformedLines() throws IOException {
    Files.writeString(envFile, "no_equals_here\n=missing_key\nGOOD=ok\n");
    MockEnvironment env = new MockEnvironment();

    DotenvEnvironmentPostProcessor.apply(env, envFile);

    assertThat(env.getProperty("GOOD")).isEqualTo("ok");
  }
}
