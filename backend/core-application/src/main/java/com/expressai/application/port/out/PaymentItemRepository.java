package com.expressai.application.port.out;

import com.expressai.domain.id.PaymentId;
import java.util.List;

/**
 * Persistence port for per-payment line items — the snapshot of what was in the cart at
 * checkout-creation time. Read by the webhook handler on {@code checkout.session.completed} to
 * decrement stock; not part of the Payment aggregate because line items are an audit-style log
 * that doesn't need full ORM lifecycle.
 */
public interface PaymentItemRepository {

  /** Persists the items for a freshly-minted payment. All-or-nothing — callers should wrap in
   *  the same transaction as the Payment save. */
  void saveAll(PaymentId paymentId, List<PaymentItem> items);

  List<PaymentItem> findByPaymentId(PaymentId paymentId);

  record PaymentItem(
      String retailerId,
      long quantity,
      long unitAmountMinor,
      String currency,
      String nameSnapshot) {}
}
