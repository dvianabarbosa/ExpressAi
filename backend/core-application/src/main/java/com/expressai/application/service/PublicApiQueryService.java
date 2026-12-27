package com.expressai.application.service;

import com.expressai.application.catalog.BotCatalogProducts;
import com.expressai.application.port.in.PublicApiQueryUseCase;
import com.expressai.application.port.out.AppointmentRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.PaymentRepository;
import com.expressai.application.service.support.WebhookPayloads;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.PaymentStatus;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public final class PublicApiQueryService implements PublicApiQueryUseCase {

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final PaymentRepository payments;
  private final AppointmentRepository appointments;
  private final BotCatalogProducts catalogProducts;

  public PublicApiQueryService(
      BotRepository bots,
      ConversationRepository conversations,
      PaymentRepository payments,
      AppointmentRepository appointments,
      BotCatalogProducts catalogProducts) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.payments = Objects.requireNonNull(payments, "payments");
    this.appointments = Objects.requireNonNull(appointments, "appointments");
    this.catalogProducts = Objects.requireNonNull(catalogProducts, "catalogProducts");
  }

  @Override
  public Page listCustomers(BotId botId, int offset, int limit) {
    requireIntegrations(botId);
    List<Map<String, Object>> all = conversations.findVisibleByBotId(botId).stream()
        .map(WebhookPayloads::customer)
        .toList();
    return page(all, offset, limit);
  }

  @Override
  public Optional<Map<String, Object>> getCustomer(BotId botId, ConversationId customerId) {
    requireIntegrations(botId);
    return conversations.findById(customerId)
        .filter(conversation -> !conversation.isManager() && conversation.botId().equals(botId))
        .map(WebhookPayloads::customer);
  }

  @Override
  public Page listOrders(BotId botId, String status, int offset, int limit) {
    requireIntegrations(botId);
    PaymentStatus filter = parseStatus(status);
    List<Map<String, Object>> all = payments.findByBotId(botId).stream()
        .filter(payment -> filter == null || payment.status() == filter)
        .map(WebhookPayloads::order)
        .toList();
    return page(all, offset, limit);
  }

  @Override
  public Page listAppointments(BotId botId, int offset, int limit) {
    requireIntegrations(botId);
    List<Map<String, Object>> all = appointments.findByBotId(botId).stream()
        .map(WebhookPayloads::appointment)
        .toList();
    return page(all, offset, limit);
  }

  @Override
  public Page listProducts(BotId botId, int offset, int limit) {
    requireIntegrations(botId);
    List<Map<String, Object>> all = catalogProducts.productsFor(botId).stream()
        .map(WebhookPayloads::product)
        .toList();
    return page(all, offset, limit);
  }

  private void requireIntegrations(BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    if (!bot.hasCapability(Bot.CAPABILITY_INTEGRATIONS)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INTEGRATIONS);
    }
  }

  private static PaymentStatus parseStatus(String status) {
    if (status == null || status.isBlank()) {
      return null;
    }
    try {
      return PaymentStatus.valueOf(status.trim().toUpperCase());
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("unknown order status: " + status);
    }
  }

  /** In-memory offset paging over full repo lists — fine at current per-bot volumes; move to
   *  paged repo queries if a bot ever accumulates tens of thousands of rows. */
  private static Page page(List<Map<String, Object>> all, int offset, int limit) {
    int from = Math.min(Math.max(offset, 0), all.size());
    int to = Math.min(from + limit, all.size());
    return new Page(all.subList(from, to), to < all.size(), from, limit);
  }
}
