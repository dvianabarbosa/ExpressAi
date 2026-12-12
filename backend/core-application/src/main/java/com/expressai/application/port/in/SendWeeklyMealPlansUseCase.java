package com.expressai.application.port.in;

/** Weekly meal-plan fan-out (the MEAL_PLANNER automation). Invoked by the scheduled job on a
 *  short interval (e.g. every 15 minutes); the implementation decides which subscribed customers
 *  are due in their bot's local timezone — send day reached, send hour passed, nothing sent yet
 *  that local day — and pushes each a personalised plan. Returns a small summary so the caller
 *  (and tests) can assert how many messages went out. */
public interface SendWeeklyMealPlansUseCase {

  Result run();

  record Result(int botsConsidered, int messagesSent) {}
}
