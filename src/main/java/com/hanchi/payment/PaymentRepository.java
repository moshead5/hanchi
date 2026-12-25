package com.hanchi.payment;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByMerchantIdAndOrderId(Long merchantId, String orderId);
}
