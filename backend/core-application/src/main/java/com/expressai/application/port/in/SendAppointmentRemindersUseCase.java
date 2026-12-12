package com.expressai.application.port.in;

/** Pre-appointment reminder dispatch. Invoked by the scheduler on the same tick as the other
 *  reminder jobs; for each SCHEDULED {@code Appointment} whose event time is within its bot's
 *  configured lead (default 24h), the customer is texted — via the bot's approved appointment
 *  template when configured (the only channel outside the WhatsApp 24h window), else free-form
 *  AI text when the customer messaged recently. The appointment is marked REMINDED before the
 *  send (claim-before-send) so a crash never double-texts. */
public interface SendAppointmentRemindersUseCase {

  Result run();

  record Result(int considered, int messagesSent) {}
}
