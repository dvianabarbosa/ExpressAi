package com.expressai.application.service.support;

import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.domain.entity.Appointment;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Payment;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Builds the {@code data} object of webhook payloads — and the resource objects of the public
 * REST API, which share the same wire format. Naming is snake_case; "customer" is a
 * {@link Conversation}, "order" a {@link Payment}, "product" a {@link CatalogProduct} — the
 * public vocabulary decouples the API from internal entity names.
 */
public final class WebhookPayloads {

  private WebhookPayloads() {}

  public static Map<String, Object> customer(Conversation conversation) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("id", conversation.id().value());
    data.put("channel", conversation.channel().name().toLowerCase());
    data.put("phone", conversation.displayPhone().orElse(null));
    data.put("display_name",
        conversation.externalUsername().or(conversation::displayPhone).orElse(null));
    data.put("completed_order_count", conversation.completedOrderCount());
    data.put("first_order_at", conversation.firstOrderAt().map(Object::toString).orElse(null));
    data.put("marketing_opt_out", conversation.isMarketingOptedOut());
    // What the bot remembers about this customer (spec 2026-09-07 §6). Owner's own integrations
    // only; an empty object, not null, so consumers can index it without a null check.
    Map<String, Object> memory = new LinkedHashMap<>();
    conversation.customerMemory().ifPresent(m ->
        m.facts().forEach(f -> memory.put(f.key(), f.value())));
    data.put("memory", memory);
    data.put("created_at", conversation.createdAt().toString());
    return data;
  }

  public static Map<String, Object> order(Payment payment) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("id", payment.id().value());
    data.put("status", payment.status().name().toLowerCase());
    data.put("customer_id", payment.conversationId().value());
    data.put("amount_minor", payment.amountMinor().orElse(null));
    data.put("currency", payment.currency().orElse(null));
    data.put("checkout_url", payment.stripeCheckoutUrl().orElse(null));
    data.put("created_at", payment.createdAt().toString());
    data.put("completed_at", payment.completedAt().map(Object::toString).orElse(null));
    return data;
  }

  public static Map<String, Object> appointment(Appointment appointment) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("id", appointment.id().value());
    data.put("customer_id", appointment.conversationId().value());
    data.put("status", appointment.status().name().toLowerCase());
    data.put("appointment_at", appointment.appointmentAt().toString());
    data.put("summary", appointment.summary());
    data.put("created_at", appointment.createdAt().toString());
    return data;
  }

  public static Map<String, Object> product(CatalogProduct p) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("id", p.retailerId());
    data.put("name", p.name());
    data.put("description", p.description());
    data.put("amount_minor", p.amountMinor());
    data.put("currency", p.currency());
    data.put("stock_quantity", p.inventory());
    data.put("available", p.available());
    data.put("image_url", p.imageUrl());
    data.put("category", p.category());
    return data;
  }
}
