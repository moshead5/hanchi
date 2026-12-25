package com.hanchi.payment;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface PaymentRefundRepository extends JpaRepository<PaymentRefund, Long> {

    Optional<PaymentRefund> findByMerchantIdAndRefundKey(Long merchantId, String refundKey);
}
