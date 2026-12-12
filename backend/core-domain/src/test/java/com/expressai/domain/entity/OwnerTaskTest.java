package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.OwnerTaskId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class OwnerTaskTest {

  private static final Instant T0 = Instant.parse("2026-09-09T10:00:00Z");

  private static OwnerTask queued() {
    return OwnerTask.queue(OwnerTaskId.of("t-1"), BotId.of("b-1"), ConversationId.of("c-1"),
        "  Find 15 catering suppliers\n in Castellón  ", T0);
  }

  @Test
  void queueSanitisesTheGoalAndStartsQueued() {
    OwnerTask t = queued();
    assertThat(t.goal()).isEqualTo("Find 15 catering suppliers in Castellón");
    assertThat(t.status()).isEqualTo(OwnerTask.Status.QUEUED);
    assertThat(t.active()).isTrue();
    assertThat(t.rounds()).isZero();
    assertThat(t.createdAt()).isEqualTo(T0);
    assertThat(t.updatedAt()).isEqualTo(T0);
    assertThat(t.startedAt()).isEmpty();
  }

  @Test
  void queueRefusesABlankGoalAndCapsALongOne() {
    assertThatThrownBy(() -> OwnerTask.queue(OwnerTaskId.of("t"), BotId.of("b"),
        ConversationId.of("c"), "  \n ", T0)).isInstanceOf(IllegalArgumentException.class);
    String longGoal = "x".repeat(OwnerTask.MAX_GOAL_LENGTH + 50);
    OwnerTask t = OwnerTask.queue(OwnerTaskId.of("t"), BotId.of("b"), ConversationId.of("c"),
        longGoal, T0);
    assertThat(t.goal().codePointCount(0, t.goal().length())).isEqualTo(OwnerTask.MAX_GOAL_LENGTH);
  }

  @Test
  void happyPathRunsThroughDoneAndDelivered() {
    OwnerTask t = queued();
    t.start(T0.plusSeconds(1));
    assertThat(t.status()).isEqualTo(OwnerTask.Status.RUNNING);
    assertThat(t.startedAt()).contains(T0.plusSeconds(1));
    t.roundDone(T0.plusSeconds(2));
    t.noteProgress(" 6 of 15\nverified ", T0.plusSeconds(3));
    t.roundDone(T0.plusSeconds(4));
    assertThat(t.rounds()).isEqualTo(2);
    assertThat(t.progress()).contains("6 of 15 verified");
    assertThat(t.updatedAt()).isEqualTo(T0.plusSeconds(4));
    t.complete("Here are 15 suppliers…", T0.plusSeconds(5));
    assertThat(t.status()).isEqualTo(OwnerTask.Status.DONE);
    assertThat(t.report()).contains("Here are 15 suppliers…");
    assertThat(t.finishedAt()).contains(T0.plusSeconds(5));
    assertThat(t.active()).isFalse();
    assertThat(t.undelivered()).isTrue();
    t.markDelivered(T0.plusSeconds(6));
    assertThat(t.deliveredAt()).contains(T0.plusSeconds(6));
    assertThat(t.undelivered()).isFalse();
  }

  @Test
  void releaseDeliveryPutsAClaimedReportBackInTheQueue() {
    OwnerTask t = queued();
    t.start(T0);
    t.complete("the report", T0.plusSeconds(1));
    t.markDelivered(T0.plusSeconds(2)); // the delivery claim
    assertThat(t.undelivered()).isFalse();
    t.releaseDelivery(); // the send failed
    assertThat(t.deliveredAt()).isEmpty();
    assertThat(t.undelivered()).isTrue();

    OwnerTask running = queued();
    running.start(T0);
    assertThatThrownBy(running::releaseDelivery).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void failFromQueuedOrRunningKeepsTheReason() {
    OwnerTask t = queued();
    t.fail("lost after a restart", T0.plusSeconds(1));
    assertThat(t.status()).isEqualTo(OwnerTask.Status.FAILED);
    assertThat(t.error()).contains("lost after a restart");
    assertThat(t.undelivered()).isTrue();
  }

  @Test
  void cancelIsFinalAndNeedsNoDelivery() {
    OwnerTask t = queued();
    t.start(T0);
    t.cancel(T0.plusSeconds(1));
    assertThat(t.status()).isEqualTo(OwnerTask.Status.CANCELLED);
    assertThat(t.finishedAt()).contains(T0.plusSeconds(1));
    assertThat(t.deliveredAt()).contains(T0.plusSeconds(1));
    assertThat(t.undelivered()).isFalse();
  }

  @Test
  void illegalTransitionsThrow() {
    OwnerTask t = queued();
    assertThatThrownBy(() -> t.complete("x", T0)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> t.roundDone(T0)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> t.markDelivered(T0)).isInstanceOf(IllegalStateException.class);
    t.start(T0);
    assertThatThrownBy(() -> t.start(T0)).isInstanceOf(IllegalStateException.class);
    t.complete("done", T0);
    assertThatThrownBy(() -> t.fail("x", T0)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> t.cancel(T0)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void progressNoteIsCappedAndNullClears() {
    OwnerTask t = queued();
    t.start(T0);
    t.noteProgress("p".repeat(OwnerTask.MAX_PROGRESS_LENGTH + 10), T0);
    assertThat(t.progress().orElseThrow().length()).isEqualTo(OwnerTask.MAX_PROGRESS_LENGTH);
    t.noteProgress("   ", T0);
    assertThat(t.progress()).isEmpty();
  }
}
