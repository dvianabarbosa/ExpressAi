package com.expressai;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Reads a {@code .env} file from the current working directory at startup and exposes its keys
 * as a property source — but only for keys not already set in the environment, so a real
 * {@code AWS_ACCESS_KEY_ID} export still wins.
 *
 * <p>Format: one {@code KEY=VALUE} per line. Lines starting with {@code #} and blank lines are
 * ignored. Values may be wrapped in single or double quotes; quotes are stripped. No
 * variable substitution — by design, a {@code .env} is a flat key-value file.
 *
 * <p>Registered via {@code META-INF/spring.factories}. A missing {@code .env} is the normal case
 * in production where env vars come from the orchestrator — failure to read is non-fatal.
 */
public class DotenvEnvironmentPostProcessor implements EnvironmentPostProcessor {

  private static final String SOURCE_NAME = "dotenv";

  @Override
  public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication app) {
    apply(env, Path.of(".env"));
  }

  /** Visible for testing. */
  static void apply(ConfigurableEnvironment env, Path file) {
    if (!Files.isRegularFile(file)) {
      return;
    }
    Map<String, Object> entries = new LinkedHashMap<>();
    try {
      for (String line : Files.readAllLines(file)) {
        String trimmed = line.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("#")) {
          continue;
        }
        int eq = trimmed.indexOf('=');
        if (eq <= 0) {
          continue;
        }
        String key = trimmed.substring(0, eq).trim();
        String value = stripQuotes(trimmed.substring(eq + 1).trim());
        if (env.getProperty(key) == null) {
          entries.put(key, value);
        }
      }
    } catch (IOException ignored) {
      return;
    }
    if (!entries.isEmpty()) {
      env.getPropertySources().addLast(new MapPropertySource(SOURCE_NAME, entries));
    }
  }

  private static String stripQuotes(String value) {
    if (value.length() >= 2) {
      char first = value.charAt(0);
      char last = value.charAt(value.length() - 1);
      if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
        return value.substring(1, value.length() - 1);
      }
    }
    return value;
  }
}
