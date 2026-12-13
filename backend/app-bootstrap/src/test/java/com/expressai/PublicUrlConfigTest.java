package com.expressai;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/** The instance's own URL, sender and recipients come from configuration; none defaults to an
 *  ExpressAi address. Resolves the shipped application.yml with a controlled environment. */
class PublicUrlConfigTest {

  private static StandardEnvironment environment(Map<String, Object> variables) throws IOException {
    StandardEnvironment env = new StandardEnvironment();
    env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
    env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
    env.getPropertySources().addLast(new MapPropertySource("variables", variables));
    List<PropertySource<?>> yaml =
        new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"));
    yaml.forEach(env.getPropertySources()::addLast);
    return env;
  }

  @Test
  void everyUrlDerivesFromPublicAppUrl() throws IOException {
    StandardEnvironment env = environment(Map.of("PUBLIC_APP_URL", "https://bots.example.org"));

    assertThat(env.getProperty("expressai.app.base-url")).isEqualTo("https://bots.example.org");
    assertThat(env.getProperty("expressai.spend.dashboard-url"))
        .isEqualTo("https://bots.example.org/dashboard/billing#ai-keys");
  }

  @Test
  void theOlderAppBaseUrlNameStillWorks() throws IOException {
    StandardEnvironment env = environment(Map.of("APP_BASE_URL", "https://legacy.example.org"));

    assertThat(env.getProperty("expressai.app.base-url")).isEqualTo("https://legacy.example.org");
    assertThat(env.getProperty("expressai.spend.dashboard-url"))
        .isEqualTo("https://legacy.example.org/dashboard/billing#ai-keys");
  }

  @Test
  void anExplicitDashboardUrlWins() throws IOException {
    StandardEnvironment env = environment(Map.of("PUBLIC_APP_URL", "https://bots.example.org",
        "SPEND_DASHBOARD_URL", "https://keys.example.org/ai"));

    assertThat(env.getProperty("expressai.spend.dashboard-url"))
        .isEqualTo("https://keys.example.org/ai");
  }

  @Test
  void nothingDefaultsToAnExpressAiAddress() throws IOException {
    StandardEnvironment env = environment(Map.of());

    assertThat(env.getProperty("expressai.app.base-url")).isEqualTo("http://localhost:8080");
    assertThat(env.getProperty("expressai.spend.dashboard-url"))
        .isEqualTo("http://localhost:8080/dashboard/billing#ai-keys");
    assertThat(env.getProperty("expressai.mail.from")).isEmpty();
    assertThat(env.getProperty("expressai.spend.alerts.to")).isEmpty();
    assertThat(env.getProperty("expressai.admin.emails")).isEmpty();
    assertThat(env.getProperty("expressai.plans.default-plan")).isEmpty();
  }

  @Test
  void defaultPlanSettingMapsFromEnvironment() throws IOException {
    StandardEnvironment env = environment(Map.of("EXPRESSAI_DEFAULT_PLAN", "BASIC"));

    assertThat(env.getProperty("expressai.plans.default-plan")).isEqualTo("BASIC");
  }
}
