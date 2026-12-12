package com.expressai.domain.id;

public record WebhookEndpointId(String value) {

  public WebhookEndpointId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("webhook endpoint id must not be blank");
    }
  }

  public static WebhookEndpointId of(String value) {
    return new WebhookEndpointId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
