package com.expressai.domain.enums;

/** Lifecycle of a customer {@link com.expressai.domain.entity.Appointment}. SCHEDULED rows are the
 *  reminder scheduler's work queue; REMINDED means the pre-appointment reminder was dispatched
 *  (claimed) and the row is done; CANCELLED rows are kept for history but never remind. */
public enum AppointmentStatus {
  SCHEDULED,
  REMINDED,
  CANCELLED
}
