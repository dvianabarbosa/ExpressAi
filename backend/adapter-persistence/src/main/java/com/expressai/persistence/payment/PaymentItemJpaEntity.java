package com.expressai.persistence.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;

/** Composite-key row of {@code payment_items}: one per (payment, Meta retailer id). */
@Entity
@Table(name = "payment_items")
@IdClass(PaymentItemJpaEntity.PK.class)
public class PaymentItemJpaEntity {

  @Id
  @Column(name = "payment_id", nullable = false)
  private String paymentId;

  @Id
  @Column(name = "retailer_id", nullable = false)
  private String retailerId;

  @Column(name = "quantity", nullable = false)
  private long quantity;

  @Column(name = "unit_amount_minor", nullable = false)
  private long unitAmountMinor;

  @Column(name = "currency", nullable = false, length = 3)
  private String currency;

  @Column(name = "name_snapshot", nullable = false, columnDefinition = "TEXT")
  private String nameSnapshot;

  protected PaymentItemJpaEntity() {}

  public PaymentItemJpaEntity(
      String paymentId,
      String retailerId,
      long quantity,
      long unitAmountMinor,
      String currency,
      String nameSnapshot) {
    this.paymentId = paymentId;
    this.retailerId = retailerId;
    this.quantity = quantity;
    this.unitAmountMinor = unitAmountMinor;
    this.currency = currency;
    this.nameSnapshot = nameSnapshot;
  }

  public String getPaymentId() { return paymentId; }
  public String getRetailerId() { return retailerId; }
  public long getQuantity() { return quantity; }
  public long getUnitAmountMinor() { return unitAmountMinor; }
  public String getCurrency() { return currency; }
  public String getNameSnapshot() { return nameSnapshot; }

  /** JPA composite-key class — required for @IdClass. */
  public static class PK implements Serializable {
    private String paymentId;
    private String retailerId;

    public PK() {}

    public PK(String paymentId, String retailerId) {
      this.paymentId = paymentId;
      this.retailerId = retailerId;
    }

    @Override
    public boolean equals(Object o) {
      if (this == o) return true;
      if (!(o instanceof PK pk)) return false;
      return Objects.equals(paymentId, pk.paymentId)
          && Objects.equals(retailerId, pk.retailerId);
    }

    @Override
    public int hashCode() {
      return Objects.hash(paymentId, retailerId);
    }
  }
}
