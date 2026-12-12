package com.expressai.application.whatsapp;

import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.OrderItem;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.OrderPayload;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.MessageRole;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

public final class CatalogOrderFlow {

  private static final Pattern CHECKOUT_TRIGGER =
      Pattern.compile("\\b(checkout|finalizar|resumen|carrito)\\b");
  private static final String SELECTION_PREFIX = "Añadido a tu carrito: ";
  private static final String CATALOG_ORDER_PREFIX = "[Pedido por catálogo de WhatsApp]";
  private static final Pattern CATALOG_ORDER_LINE =
      Pattern.compile("^- (?<title>.+?) x(?<qty>\\d+)(?: @ .*)?$");
  private static final String EMPTY_CART_MESSAGE =
      "Tu carrito está vacío. Escribe menu para ver el catálogo.";
  private static final String SUMMARY_FOOTER =
      "Pásame tu dirección, piso y método de pago.";
  private static final String ORDER_RECEIVED_HEADER = "¡Recibimos tu pedido por WhatsApp!";
  private static final String ORDER_CONFIRMATION_FOOTER =
      "Por favor confírmame que el pedido está correcto y pásame tu nombre, dirección"
          + " (o si prefieres recoger) y forma de pago. Solo enviaré la confirmación al"
          + " equipo cuando tú lo confirmes.";

  public boolean isCheckoutRequest(String text) {
    return CHECKOUT_TRIGGER.matcher(normalize(text)).find();
  }

  public String selectionAcknowledgement(String title) {
    String item = requireTitle(title);
    return SELECTION_PREFIX + item + "\nEscribe checkout para ver el resumen.";
  }

  public String orderReceivedSummary(OrderPayload order) {
    return orderReceivedSummary(order, List.of(), Map.of());
  }

  public String orderReceivedSummary(OrderPayload order, List<CartItem> cartItems) {
    return orderReceivedSummary(order, cartItems, Map.of());
  }

  public String orderReceivedSummary(
      OrderPayload order, List<CartItem> cartItems, Map<String, String> titlesBySku) {
    Objects.requireNonNull(order, "order");
    List<CartItem> preferredItems = cartItems == null ? List.of() : cartItems;
    Map<String, String> titles = titlesBySku == null ? Map.of() : titlesBySku;
    StringBuilder out = new StringBuilder(ORDER_RECEIVED_HEADER).append("\n\n");
    if (order.hasItems()) {
      double total = 0;
      for (int i = 0; i < order.items().size(); i++) {
        OrderItem item = order.items().get(i);
        out.append("- ")
            .append(resolveDisplayTitle(item.productRetailerId(), preferredItems, i, titles))
            .append(" x")
            .append(item.quantity());
        if (item.unitPrice() > 0) {
          out.append(" — ").append(formatAmount(item.lineTotal()));
          String currency = blankToNull(item.currency());
          if (currency != null) {
            out.append(' ').append(currency);
          }
        }
        out.append('\n');
        total += item.lineTotal();
      }
      if (total > 0) {
        out.append("\nTotal: ").append(formatAmount(total));
        String currency = orderCurrency(order);
        if (currency != null) {
          out.append(' ').append(currency);
        }
        out.append('\n');
      }
    }
    if (!order.note().isBlank()) {
      out.append("\nNota del cliente: ").append(order.note()).append('\n');
    }
    out.append('\n').append(ORDER_CONFIRMATION_FOOTER);
    return out.toString();
  }

  public String displayNameForSku(String sku) {
    return humanizeSku(sku);
  }

  public String checkoutSummary(Conversation conversation) {
    Objects.requireNonNull(conversation, "conversation");
    List<CartItem> items = currentCart(conversation);
    if (items.isEmpty()) {
      return EMPTY_CART_MESSAGE;
    }
    StringBuilder out = new StringBuilder("Resumen de tu carrito:\n");
    for (CartItem item : items) {
      out.append("- ")
          .append(item.title())
          .append(" x")
          .append(item.quantity())
          .append('\n');
    }
    out.append('\n').append(SUMMARY_FOOTER);
    return out.toString();
  }

  public List<CartItem> currentCart(Conversation conversation) {
    Objects.requireNonNull(conversation, "conversation");
    Map<String, CartItemAccumulator> items = new LinkedHashMap<>();
    for (Message message : conversation.messages()) {
      if (message.role() == MessageRole.USER) {
        if (isCheckoutRequest(message.content())) {
          items.clear();
          continue;
        }
        for (CartItem catalogItem : parseCatalogOrderItems(message.content())) {
          items.computeIfAbsent(catalogItem.title(), CartItemAccumulator::new)
              .add(catalogItem.quantity());
        }
        continue;
      }
      if (message.role() != MessageRole.ASSISTANT) {
        continue;
      }
      if (message.manualReply()) {
        continue;
      }
      String title = selectionTitle(message.content());
      if (title == null) {
        continue;
      }
      items.computeIfAbsent(title, CartItemAccumulator::new).increment();
    }
    return items.values().stream().map(CartItemAccumulator::toCartItem).toList();
  }

  private static List<CartItem> parseCatalogOrderItems(String content) {
    if (content == null || !content.startsWith(CATALOG_ORDER_PREFIX)) {
      return List.of();
    }
    List<CartItem> parsed = new java.util.ArrayList<>();
    for (String line : content.split("\\r?\\n")) {
      java.util.regex.Matcher m = CATALOG_ORDER_LINE.matcher(line.trim());
      if (!m.matches()) {
        continue;
      }
      String title = m.group("title").trim();
      int qty;
      try {
        qty = Integer.parseInt(m.group("qty"));
      } catch (NumberFormatException e) {
        continue;
      }
      if (title.isEmpty() || qty <= 0) {
        continue;
      }
      parsed.add(new CartItem(title, qty));
    }
    return parsed;
  }

  private static String selectionTitle(String content) {
    if (content == null || !content.startsWith(SELECTION_PREFIX)) {
      return null;
    }
    String remainder = content.substring(SELECTION_PREFIX.length());
    int newline = remainder.indexOf('\n');
    String title = newline >= 0 ? remainder.substring(0, newline) : remainder;
    title = title.trim();
    return title.isEmpty() ? null : title;
  }

  private static String normalize(String value) {
    if (value == null) {
      return "";
    }
    return Normalizer.normalize(value, Normalizer.Form.NFD)
        .replaceAll("\\p{M}+", "")
        .toLowerCase(Locale.ROOT)
        .trim();
  }

  private static String requireTitle(String title) {
    if (title == null || title.isBlank()) {
      throw new IllegalArgumentException("title must not be blank");
    }
    return title.trim();
  }

  private static String humanizeSku(String sku) {
    if (sku == null || sku.isBlank()) {
      return "(item)";
    }
    String trimmed = sku.trim();
    String stripped = trimmed.startsWith("menu-") ? trimmed.substring("menu-".length())
        : trimmed.startsWith("extra-") ? trimmed.substring("extra-".length())
        : trimmed;
    String spaced = stripped.replace('-', ' ').replace('_', ' ').trim();
    if (spaced.isEmpty()) {
      return trimmed;
    }
    StringBuilder out = new StringBuilder(spaced.length());
    boolean capitalizeNext = true;
    for (char c : spaced.toCharArray()) {
      if (Character.isWhitespace(c)) {
        out.append(c);
        capitalizeNext = true;
      } else if (capitalizeNext) {
        out.append(Character.toUpperCase(c));
        capitalizeNext = false;
      } else {
        out.append(c);
      }
    }
    return out.toString();
  }

  private static String resolveDisplayTitle(
      String sku, List<CartItem> preferredItems, int index, Map<String, String> titlesBySku) {
    if (sku != null && titlesBySku != null) {
      String fromMeta = titlesBySku.get(sku);
      if (fromMeta != null && !fromMeta.isBlank()) {
        return fromMeta.trim();
      }
    }
    if (index >= 0 && index < preferredItems.size()) {
      String title = preferredItems.get(index).title();
      if (title != null && !title.isBlank()) {
        return title.trim();
      }
    }
    return humanizeSku(sku);
  }

  private static String formatAmount(double amount) {
    return String.format(Locale.ROOT, "%.2f", amount);
  }

  private static String orderCurrency(OrderPayload order) {
    String currency = blankToNull(order.currency());
    if (currency != null) {
      return currency;
    }
    for (OrderItem item : order.items()) {
      String fromItem = blankToNull(item.currency());
      if (fromItem != null) {
        return fromItem;
      }
    }
    return null;
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  public record CartItem(String title, int quantity) {}

  private static final class CartItemAccumulator {
    private final String title;
    private int quantity;

    private CartItemAccumulator(String title) {
      this.title = title;
    }

    private void increment() {
      quantity++;
    }

    private void add(int amount) {
      if (amount > 0) {
        quantity += amount;
      }
    }

    private CartItem toCartItem() {
      return new CartItem(title, quantity);
    }
  }
}
