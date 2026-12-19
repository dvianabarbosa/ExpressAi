package com.expressai.application.spend;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.AiKeyRemovalNotices;
import com.expressai.application.port.out.AiKeyRemovalNotices.Pending;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AiKeyRemovalNoticeServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-13T10:00:00Z");

  private final List<Pending> rows = new ArrayList<>();
  private final Set<String> claimed = new HashSet<>();
  private final List<String> sent = new ArrayList<>();
  private boolean failSend;

  private final AiKeyRemovalNotices notices = new AiKeyRemovalNotices() {
    @Override
    public List<Pending> unnotified() {
      return rows.stream().filter(p -> !claimed.contains(p.userId())).toList();
    }

    @Override
    public boolean claim(String userId, Instant at) {
      return claimed.add(userId);
    }
  };

  private AiKeyRemovalNoticeService service(boolean mailEnabled) {
    return new AiKeyRemovalNoticeService(notices, (to, subject, body) -> {
      if (failSend) {
        throw new IllegalStateException("smtp down");
      }
      sent.add(to + "|" + subject + "|" + body);
    }, () -> NOW, mailEnabled);
  }

  @Test
  void eachOwnerGetsOneEmailNamingTheirProvidersAndConsoles() {
    rows.add(new Pending("u1", "a@x.test", "en", List.of("ANTHROPIC", "OPENAI")));
    rows.add(new Pending("u2", "b@x.test", "es", List.of("GEMINI")));
    AiKeyRemovalNoticeService service = service(true);

    assertThat(service.notifyPending()).isEqualTo(2);
    assertThat(service.notifyPending()).isZero();

    assertThat(sent).hasSize(2);
    assertThat(sent.get(0)).startsWith("a@x.test|").contains("revoke it")
        .contains("Anthropic, OpenAI")
        .contains("https://console.anthropic.com/settings/keys")
        .contains("https://platform.openai.com/api-keys")
        .doesNotContain("Gemini");
    assertThat(sent.get(1)).startsWith("b@x.test|").contains("revócala")
        .contains("Gemini").contains("https://aistudio.google.com/app/apikey");
  }

  @Test
  void aFailedSendKeepsTheClaimSoTheOwnerIsNotEmailedAgain() {
    rows.add(new Pending("u1", "a@x.test", "en", List.of("ANTHROPIC")));
    failSend = true;
    AiKeyRemovalNoticeService service = service(true);

    assertThat(service.notifyPending()).isZero();
    assertThat(claimed).containsExactly("u1");

    failSend = false;
    assertThat(service.notifyPending()).isZero();
    assertThat(sent).isEmpty();
  }

  @Test
  void withoutPlatformMailNothingIsClaimedAndTheRowsWait() {
    rows.add(new Pending("u1", "a@x.test", "en", List.of("ANTHROPIC")));
    AiKeyRemovalNoticeService off = service(false);

    assertThat(off.notifyPending()).isZero();
    assertThat(claimed).isEmpty();

    assertThat(service(true).notifyPending()).isEqualTo(1);
  }

  @Test
  void withoutPlatformMailOneWarningNamesTheOwnersWaiting() {
    rows.add(new Pending("u1", "a@x.test", "en", List.of("ANTHROPIC")));
    rows.add(new Pending("u2", "b@x.test", "en", List.of("OPENAI")));
    List<String> warnings = new ArrayList<>();

    new AiKeyRemovalNoticeService(notices, (to, subject, body) -> sent.add(to), () -> NOW, false,
        warnings::add).warnIfUndeliverable();

    assertThat(warnings).singleElement().asString()
        .contains("2 owner(s)").contains("MAIL_FROM");
  }

  @Test
  void noWarningWhenMailIsOnOrNobodyWaits() {
    List<String> warnings = new ArrayList<>();
    new AiKeyRemovalNoticeService(notices, (to, subject, body) -> sent.add(to), () -> NOW, false,
        warnings::add).warnIfUndeliverable();
    rows.add(new Pending("u1", "a@x.test", "en", List.of("ANTHROPIC")));
    new AiKeyRemovalNoticeService(notices, (to, subject, body) -> sent.add(to), () -> NOW, true,
        warnings::add).warnIfUndeliverable();

    assertThat(warnings).isEmpty();
  }
}
