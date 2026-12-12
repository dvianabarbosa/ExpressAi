package com.expressai.domain.enums;

/**
 * Events a bot owner can subscribe an outbound webhook endpoint to. Wire names follow the
 * {@code resource.action} convention used by Stripe-style APIs ({@code customer.created}).
 */
public enum WebhookEventType {
  CUSTOMER_CREATED("customer.created"),
  CUSTOMER_UPDATED("customer.updated"),
  ORDER_CREATED("order.created"),
  ORDER_PAID("order.paid"),
  ORDER_CANCELLED("order.cancelled"),
  /** An inbound WhatsApp text or template quick-reply tap (opt-in; never part of a default set). */
  MESSAGE_RECEIVED("message.received");

  private final String wireName;

  WebhookEventType(String wireName) {
    this.wireName = wireName;
  }

  public String wireName() {
    return wireName;
  }

  public static WebhookEventType fromWireName(String wireName) {
    for (WebhookEventType type : values()) {
      if (type.wireName.equals(wireName)) {
        return type;
      }
    }
    throw new IllegalArgumentException("unknown webhook event type: " + wireName);
  }
}
