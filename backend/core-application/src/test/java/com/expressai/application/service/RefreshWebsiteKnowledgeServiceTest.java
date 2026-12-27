package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WebsiteKnowledgeException;
import com.expressai.application.port.out.WebsiteKnowledgeGateway;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.WebsiteKnowledgeStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BusinessProfile;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RefreshWebsiteKnowledgeServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-03T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");

  @Mock private BotRepository bots;
  @Mock private WebsiteKnowledgeGateway gateway;
  @Mock private Clock clock;

  private final List<Runnable> submitted = new ArrayList<>();
  private final Executor executor = submitted::add;
  private RefreshWebsiteKnowledgeService service;
  private Bot bot;

  @BeforeEach
  void setUp() {
    service = new RefreshWebsiteKnowledgeService(
        bots, gateway, clock, executor, (id, change) -> change.get());
    bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "p", NOW.minusSeconds(3600));
    bot.setBusinessProfile(new BusinessProfile("https://ana.example", null, null, null, null,
        null, null, null), NOW.minusSeconds(60));
  }

  @Test
  void refreshMarksPendingSavesAndSubmits() {
    bot.completeWebsiteFetch("old", NOW.minusSeconds(30));
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    Bot result = service.refresh(OWNER, BOT_ID);

    assertThat(result.websiteKnowledge().isPending()).isTrue();
    assertThat(result.websiteKnowledge().requestedAt()).isEqualTo(NOW);
    assertThat(submitted).hasSize(1);
  }

  @Test
  void refreshWithoutAWebsiteIsAConflict() {
    Bot bare = Bot.create(BOT_ID, OWNER, "Ana", "p", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bare));

    assertThatThrownBy(() -> service.refresh(OWNER, BOT_ID)).isInstanceOf(IllegalStateException.class);
    verify(bots, never()).save(any());
    assertThat(submitted).isEmpty();
  }

  @Test
  void fetchNowStoresTheBriefAsReady() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(gateway.fetchBrief("https://ana.example", "es", "Casa Ejemplo")).thenReturn("We cook.");

    service.fetchNow(BOT_ID);

    assertThat(bot.websiteKnowledge().status()).isEqualTo(WebsiteKnowledgeStatus.READY);
    assertThat(bot.websiteKnowledge().brief()).isEqualTo("We cook.");
    assertThat(bot.websiteKnowledge().fetchedAt()).isEqualTo(NOW);
    verify(bots).save(bot);
  }

  @Test
  void theFetchIsAttributedToTheBotAndTheScopeCloses() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    java.util.concurrent.atomic.AtomicReference<String> seen =
        new java.util.concurrent.atomic.AtomicReference<>();
    when(gateway.fetchBrief(anyString(), anyString(), anyString())).thenAnswer(inv -> {
      seen.set(SpendAttribution.currentBotId().orElse(null));
      return "We cook.";
    });

    service.fetchNow(BOT_ID);

    assertThat(seen.get()).isEqualTo(BOT_ID.value());
    assertThat(SpendAttribution.currentBotId()).isEmpty();
  }

  @Test
  void fetchNowLandsAFailureOnTheRow() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(gateway.fetchBrief(anyString(), anyString(), anyString()))
        .thenThrow(new WebsiteKnowledgeException("site returned 404"));

    service.fetchNow(BOT_ID);

    assertThat(bot.websiteKnowledge().status()).isEqualTo(WebsiteKnowledgeStatus.FAILED);
    assertThat(bot.websiteKnowledge().error()).isEqualTo("site returned 404");
  }

  @Test
  void anUnexpectedExceptionAlsoLandsOnTheRow() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(gateway.fetchBrief(anyString(), anyString(), anyString()))
        .thenThrow(new RuntimeException("boom"));

    service.fetchNow(BOT_ID);

    assertThat(bot.websiteKnowledge().status()).isEqualTo(WebsiteKnowledgeStatus.FAILED);
    assertThat(bot.websiteKnowledge().error()).contains("boom");
  }

  @Test
  void fetchNowSkipsARowThatIsNoLongerPending() {
    bot.completeWebsiteFetch("done", NOW.minusSeconds(10));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    service.fetchNow(BOT_ID);

    verify(gateway, never()).fetchBrief(anyString(), anyString(), anyString());
    verify(bots, never()).save(any());
  }

  @Test
  void aWebsiteChangedMidFlightDropsTheResult() {
    // First load: the site being fetched. Second load (before save): the owner changed it.
    Bot changed = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "p", NOW.minusSeconds(3600));
    changed.setBusinessProfile(new BusinessProfile("https://new.example", null, null, null, null,
        null, null, null), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot), Optional.of(changed));
    when(gateway.fetchBrief("https://ana.example", "es", "Casa Ejemplo")).thenReturn("old site");

    service.fetchNow(BOT_ID);

    verify(bots, never()).save(any());
    assertThat(changed.websiteKnowledge().isPending()).isTrue();
  }

  private final boolean[] locked = {false};

  /** Stubs load and save to note whether they ran inside the lock; returns a service over it. The
   *  caller stubs the fetch, which notes the same way. */
  private RefreshWebsiteKnowledgeService serviceRecordingTheLock(List<Boolean> underLock) {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenAnswer(inv -> {
      underLock.add(locked[0]);
      return Optional.of(bot);
    });
    when(bots.save(any(Bot.class))).thenAnswer(inv -> {
      underLock.add(locked[0]);
      return inv.getArgument(0);
    });
    return new RefreshWebsiteKnowledgeService(bots, gateway, clock, executor, (id, change) -> {
      locked[0] = true;
      try {
        return change.get();
      } finally {
        locked[0] = false;
      }
    });
  }

  @Test
  void theFetchStaysOutsideTheLockWhileTheReloadAndSaveRunInsideIt() {
    List<Boolean> underLock = new ArrayList<>();
    RefreshWebsiteKnowledgeService svc = serviceRecordingTheLock(underLock);
    when(gateway.fetchBrief(anyString(), anyString(), anyString())).thenAnswer(inv -> {
      underLock.add(locked[0]);
      return "We cook.";
    });

    svc.fetchNow(BOT_ID);

    // The first load and the fetch are outside; the reload and the save are inside.
    assertThat(underLock).containsExactly(false, false, true, true);
    assertThat(bot.websiteKnowledge().status()).isEqualTo(WebsiteKnowledgeStatus.READY);
  }

  @Test
  void aFailureIsAlsoReloadedAndSavedInsideTheLock() {
    List<Boolean> underLock = new ArrayList<>();
    RefreshWebsiteKnowledgeService svc = serviceRecordingTheLock(underLock);
    when(gateway.fetchBrief(anyString(), anyString(), anyString())).thenAnswer(inv -> {
      underLock.add(locked[0]);
      throw new WebsiteKnowledgeException("site returned 404");
    });

    svc.fetchNow(BOT_ID);

    assertThat(underLock).containsExactly(false, false, true, true);
    assertThat(bot.websiteKnowledge().status()).isEqualTo(WebsiteKnowledgeStatus.FAILED);
  }

  @Test
  void resubmitStaleSubmitsOnlyWhatTheRepositoryReturns() {
    when(clock.now()).thenReturn(NOW);
    Bot other = Bot.create(BotId.of("b-2"), OWNER, "Other", "p", NOW);
    when(bots.findWebsiteKnowledgePendingBefore(NOW.minusSeconds(300))).thenReturn(List.of(bot, other));

    int count = service.resubmitStale();

    assertThat(count).isEqualTo(2);
    assertThat(submitted).hasSize(2);
  }

  @Test
  void submitDoesNotQueueABotAlreadyWaiting() {
    service.submit(BOT_ID);
    service.submit(BOT_ID);
    service.submit(BotId.of("b-2"));

    assertThat(submitted).hasSize(2);
  }

  @Test
  void aRunThatHasStartedMayBeQueuedOnceMore() {
    // The owner changed the website mid-fetch: the running fetch will drop its brief, and this
    // second submission is what fetches the new site without waiting for the stale tick.
    when(bots.findById(BOT_ID)).thenReturn(Optional.empty());
    service.submit(BOT_ID);
    submitted.get(0).run();

    service.submit(BOT_ID);

    assertThat(submitted).hasSize(2);
  }

  @Test
  void aRejectedSubmitIsSwallowedAndReleasesTheClaim() {
    List<Runnable> accepted = new ArrayList<>();
    boolean[] reject = {true};
    Executor flaky = task -> {
      if (reject[0]) {
        throw new RejectedExecutionException("queue full");
      }
      accepted.add(task);
    };
    RefreshWebsiteKnowledgeService svc = new RefreshWebsiteKnowledgeService(
        bots, gateway, clock, flaky, (id, change) -> change.get());

    svc.submit(BOT_ID); // rejected: no throw, row stays PENDING for the stale tick
    reject[0] = false;
    svc.submit(BOT_ID); // the claim was released, so the retry is queued

    assertThat(accepted).hasSize(1);
  }
}
