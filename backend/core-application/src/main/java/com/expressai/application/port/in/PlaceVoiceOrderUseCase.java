package com.expressai.application.port.in;

import java.util.List;
import java.util.Objects;

/**
 * Takes an order the voice agent assembled during a live call, mints a real Stripe checkout for
 * it via {@link CreateOrderCheckoutUseCase}, and sends the payment link to the customer's own
 * WhatsApp thread rather than handing it back to the caller.
 *
 * <p>{@link VoiceOrderPlaced} deliberately carries no URL: an agent that never receives the link
 * cannot read it aloud, garble a digit of it, reuse a stale one from an earlier call, or invent
 * one. Everything it needs to say out loud — how many items, how much, whether the customer will
 * actually see the link — is a plain value, never a place to paste a URL by mistake.
 */
public interface PlaceVoiceOrderUseCase {

  VoiceOrderPlaced place(Command command);

  /** {@code clientOrderId} is the agent's own idempotency key: generated once per order attempt
   *  and resent unchanged on any retry (a network timeout, an agent-side reconnect mid-call).
   *  {@code PlaceVoiceOrderService} dedupes on it before Stripe is ever touched — see its class
   *  javadoc — so a retried call is a no-op, not a second checkout and a second payment link. */
  record Command(
      String conversationId, List<Line> lines, Fulfilment fulfilment, String note,
      String clientOrderId) {

    public Command {
      Objects.requireNonNull(conversationId, "conversationId");
      Objects.requireNonNull(fulfilment, "fulfilment");
      if (clientOrderId == null || clientOrderId.isBlank()) {
        throw new IllegalArgumentException("clientOrderId must not be blank");
      }
    }
  }

  /** {@code sellableId} is the only thing the agent supplies about an item — price and stock are
   *  resolved server-side by {@link CreateOrderCheckoutUseCase}, the same as every other ordering
   *  channel. A price-like field on this record would be ignored even if a caller tried to add
   *  one: nothing here reads anything but id and quantity. The field is still named
   *  {@code sellableId} — it is the wire contract with the Python voice agent ({@code
   *  voice/agent.py}) — but its value is the Meta retailer id, nothing internally generated. */
  record Line(String sellableId, long quantity) {}

  record Fulfilment(Mode mode, String address) {}

  enum Mode { DELIVERY, PICKUP }

  /** Everything that's safe to say out loud. No URL, no Stripe id, no address — the customer
   *  reads those off their own WhatsApp screen. */
  record VoiceOrderPlaced(
      String paymentId, int itemCount, long totalMinor, String currency, boolean sentToWhatsapp) {}
}
