package com.expressai.domain.id;

public record WebhookDeliveryId(String value) {

  public WebhookDeliveryId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("webhook delivery id must not be blank");
    }
  }

  public static WebhookDeliveryId of(String value) {
    return new WebhookDeliveryId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
