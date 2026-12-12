package com.expressai.domain.enums;

/**
 * Lifecycle of an outbound WhatsApp message, mirroring the values Meta emits on the
 * {@code statuses} webhook. Inbound (USER) messages stay at {@link #SENT} — the field
 * is only meaningful for messages we send.
 */
public enum MessageDeliveryStatus {
  /** Accepted by the WhatsApp Cloud API but not yet acked by the recipient device. */
  SENT,
  /** Delivered to the recipient's phone (one or two grey checks → two grey checks). */
  DELIVERED,
  /** Recipient opened the chat (blue checks). */
  READ,
  /** Delivery failed permanently. */
  FAILED;
}
