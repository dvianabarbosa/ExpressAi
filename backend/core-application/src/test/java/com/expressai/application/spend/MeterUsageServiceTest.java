package com.expressai.application.spend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.expressai.application.port.out.UsageEventRepository;
import com.expressai.domain.enums.PaidBy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MeterUsageServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-25T10:00:00Z");

  record Row(Instant at, String botId, UsageRecord usage, long cost) {}

  private final List<Row> rows = new ArrayList<>();
  private final UsageEventRepository repo = (at, botId, usage, cost) ->
      rows.add(new Row(at, botId, usage, cost));
  private final SpendPricing pricing =
      new SpendPricing(Map.of("claude-sonnet-5", ModelPrice.perToken(2, 10)), 0.01);

  private final UsageRecord chat = UsageRecord.tokens(SpendFeature.CHAT, "anthropic",
      "claude-sonnet-5", 1000, 100, 0, 0, 0);

  @Test
  void recordsCostAgainstTheScopedBot() {
    MeterUsageService meter = new MeterUsageService(repo, pricing, () -> NOW);
    try (var s = SpendAttribution.forBot("bot-1")) {
      meter.record(chat);
    }
    assertThat(rows).containsExactly(new Row(NOW, "bot-1", chat, 3_000));
  }

  @Test
  void callOutsideAnyScopeIsRecordedUnattributed() {
    new MeterUsageService(repo, pricing, () -> NOW).record(chat);
    assertThat(rows).singleElement().satisfies(r -> assertThat(r.botId()).isNull());
  }

  @Test
  void aCallIsPaidByThePlatformUnlessTheGatewayUsedTheOwnersKey() {
    MeterUsageService meter = new MeterUsageService(repo, pricing, () -> NOW);
    meter.record(chat);
    meter.record(chat.paidBy(PaidBy.OWNER));

    assertThat(rows).extracting(r -> r.usage().paidBy())
        .containsExactly(PaidBy.PLATFORM, PaidBy.OWNER);
    assertThat(new UsageRecord(SpendFeature.CHAT, "anthropic", "m", 0, 0, 0, 0, 0, 0, null)
        .paidBy()).isEqualTo(PaidBy.PLATFORM);
  }

  @Test
  void unknownModelIsRecordedAtZero() {
    UsageRecord unknown = UsageRecord.tokens(SpendFeature.CHAT, "anthropic", "mystery", 5, 5,
        0, 0, 0);
    new MeterUsageService(repo, pricing, () -> NOW).record(unknown);
    assertThat(rows).singleElement().satisfies(r -> assertThat(r.cost()).isZero());
  }

  @Test
  void repositoryFailureNeverReachesTheCaller() {
    UsageEventRepository broken = (at, botId, usage, cost) -> {
      throw new IllegalStateException("db down");
    };
    assertThatCode(() -> new MeterUsageService(broken, pricing, () -> NOW).record(chat))
        .doesNotThrowAnyException();
  }
}
