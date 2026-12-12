package com.expressai.scheduling;

import com.expressai.application.port.in.RunPendingAiTurnUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Drives the inbound-burst queue every second.
 *
 *  <p><b>Single-worker only — this design does NOT survive scale-out.</b> {@code claimDue}'s claim
 *  is atomic, so two replicas never take the same row in the same instant; that is not the
 *  problem. The problem is that {@code PendingAiTurnRepository.enqueue} sets {@code claimed_at =
 *  NULL} on conflict, which deliberately un-claims a row whose turn is still running so the
 *  mid-turn message does not wait out the 600s reclaim window. On one worker that is safe only
 *  because {@code RunPendingAiTurnService.run} blocks in {@code join()} until its whole batch is
 *  done and {@code burstTurnScheduler} has pool size 1, so the same JVM cannot tick again while a
 *  turn is in flight. A second replica has no such interlock: its tick would claim the un-claimed
 *  row and run a concurrent turn on the same conversation — a duplicate reply AND a duplicate
 *  tool side effect (a second order, email or calendar booking). Before running more than one
 *  instance, the enqueue must stop clearing {@code claimed_at} and gain a real
 *  running/re-armed distinction (e.g. a separate {@code rearmed_at} column, or a lease the worker
 *  itself releases). */
@Component
public class PendingAiTurnScheduler {

  private static final Logger log = LoggerFactory.getLogger(PendingAiTurnScheduler.class);

  private final RunPendingAiTurnUseCase runPendingTurns;

  public PendingAiTurnScheduler(RunPendingAiTurnUseCase runPendingTurns) {
    this.runPendingTurns = runPendingTurns;
  }

  @Scheduled(
      fixedDelayString = "${expressai.text.burst-tick-ms:1000}",
      scheduler = "burstTurnScheduler")
  public void tick() {
    try {
      RunPendingAiTurnUseCase.Result result = runPendingTurns.run();
      if (result.claimed() > 0) {
        log.info("burst tick: claimed={} answered={} skipped={}",
            result.claimed(), result.answered(), result.skipped());
      }
    } catch (RuntimeException ex) {
      log.error("burst tick failed", ex);
    }
  }
}
