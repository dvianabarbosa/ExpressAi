package com.expressai.application.port.in;

/** Single-fire reminder dispatch. Invoked by the scheduler on the same tick as the daily
 *  reminder job; for each due {@code OneShotReminder} a per-customer LLM message is generated
 *  using the bot's persona + the reminder's stored instruction, sent via WhatsApp, persisted as
 *  an assistant turn, and the reminder is stamped fired so subsequent ticks skip it. */
public interface SendOneShotRemindersUseCase {

  Result run();

  record Result(int considered, int messagesSent) {}
}
