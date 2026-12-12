package com.expressai.persistence.referral;

import com.expressai.application.port.out.MondayMenuVoucherRepository;
import com.expressai.domain.entity.MondayMenuVoucher;
import org.springframework.stereotype.Repository;

@Repository
public class MondayMenuVoucherRepositoryAdapter implements MondayMenuVoucherRepository {

  private final JpaMondayMenuVoucherRepository jpa;

  public MondayMenuVoucherRepositoryAdapter(JpaMondayMenuVoucherRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public MondayMenuVoucher save(MondayMenuVoucher voucher) {
    MondayMenuVoucherJpaEntity row = jpa.findById(voucher.id().value())
        .orElseGet(() -> new MondayMenuVoucherJpaEntity(
            voucher.id().value(),
            voucher.botId().value(),
            voucher.referrerConversationId().value(),
            voucher.code(),
            voucher.milestone(),
            voucher.createdAt(),
            voucher.redeemedAt().orElse(null)));
    row.setRedeemedAt(voucher.redeemedAt().orElse(null));
    jpa.save(row);
    return voucher;
  }
}
