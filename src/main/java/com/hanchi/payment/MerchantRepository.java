package com.hanchi.payment;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface MerchantRepository extends JpaRepository<Merchant, Long> {

    record MerchantRow(Long id, String name, String payoutAccountNo, LocalDateTime createdAt) {
    }

    Optional<Merchant> findByApiKeyHash(String apiKeyHash);

    @Query("""
            select new com.hanchi.payment.MerchantRepository$MerchantRow(m.id, m.name, a.accountNo, m.createdAt)
            from Merchant m join Account a on a.id = m.payoutAccountId order by m.id""")
    List<MerchantRow> findRows();
}
