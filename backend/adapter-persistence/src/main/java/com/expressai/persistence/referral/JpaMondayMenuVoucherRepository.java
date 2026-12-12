package com.expressai.persistence.referral;

import org.springframework.data.jpa.repository.JpaRepository;

interface JpaMondayMenuVoucherRepository
    extends JpaRepository<MondayMenuVoucherJpaEntity, String> {}
