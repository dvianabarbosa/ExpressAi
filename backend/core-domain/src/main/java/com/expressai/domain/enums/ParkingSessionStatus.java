package com.expressai.domain.enums;

/**
 * Lifecycle of a parking session started in chat (the ORA zona-azul flow).
 *
 * <ul>
 *   <li>{@link #AWAITING_PLATE} — the customer picked a duration but hasn't given the vehicle's
 *       registration yet; the enforcement record is incomplete.</li>
 *   <li>{@link #PENDING_PAYMENT} — plate captured, payment link issued. This is the row a warden
 *       lookup would surface today (payment itself is not wired yet).</li>
 *   <li>{@link #PAID} — reserved for when online payment goes live.</li>
 * </ul>
 */
public enum ParkingSessionStatus {
  AWAITING_PLATE,
  PENDING_PAYMENT,
  PAID
}
