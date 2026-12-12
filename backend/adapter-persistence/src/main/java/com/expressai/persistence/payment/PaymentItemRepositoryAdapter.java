package com.expressai.persistence.payment;

import com.expressai.application.port.out.PaymentItemRepository;
import com.expressai.domain.id.PaymentId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentItemRepositoryAdapter implements PaymentItemRepository {

  private final JpaPaymentItemRepository items;

  public PaymentItemRepositoryAdapter(JpaPaymentItemRepository items) {
    this.items = items;
  }

  @Override
  public void saveAll(PaymentId paymentId, List<PaymentItem> input) {
    if (input == null || input.isEmpty()) return;
    List<PaymentItemJpaEntity> rows = new ArrayList<>(input.size());
    for (PaymentItem it : input) {
      rows.add(
          new PaymentItemJpaEntity(
              paymentId.value(),
              it.retailerId(),
              it.quantity(),
              it.unitAmountMinor(),
              it.currency(),
              it.nameSnapshot()));
    }
    items.saveAll(rows);
  }

  @Override
  public List<PaymentItem> findByPaymentId(PaymentId paymentId) {
    List<PaymentItemJpaEntity> rows = items.findByPaymentId(paymentId.value());
    List<PaymentItem> out = new ArrayList<>(rows.size());
    for (PaymentItemJpaEntity row : rows) {
      out.add(
          new PaymentItem(
              row.getRetailerId(),
              row.getQuantity(),
              row.getUnitAmountMinor(),
              row.getCurrency(),
              row.getNameSnapshot()));
    }
    return out;
  }
}
