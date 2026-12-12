package com.expressai.application.port.in;

/** Drains the burst queue: runs every AI turn whose window has closed. Driven by a scheduler. */
public interface RunPendingAiTurnUseCase {

  /** @param claimed  turns taken off the queue this tick
   *  @param answered turns that produced a reply
   *  @param skipped  turns with nothing left to answer, or that failed */
  record Result(int claimed, int answered, int skipped) {}

  Result run();
}
