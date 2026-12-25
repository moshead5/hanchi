package com.hanchi.payment;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 가맹점이 자기 기록과 대조할 하루치 결제와 환불 */
@Repository
class PaymentRecords {

    record Row(Long transactionId, String type, String orderId, String refundKey, long amount, String txNo,
            LocalDateTime createdAt) {
    }

    private final JdbcClient jdbc;

    PaymentRecords(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Row> find(MerchantPrincipal merchant, LocalDate date, long cursor, int limit) {
        return jdbc.sql("""
                select t.id as transaction_id, t.type, p.order_id, r.refund_key, t.amount, t.tx_no, t.created_at
                from ledger_entry e
                join ledger_transaction t on t.id = e.transaction_id and t.type in ('PAYMENT', 'REFUND')
                left join payment_refund r on r.transaction_id = t.id
                join payment p on p.id = coalesce(r.payment_id,
                    (select id from payment where transaction_id = t.id))
                where e.account_id = :sales and e.business_date = :date and t.id > :cursor
                order by t.id limit :limit""")
                .param("sales", merchant.salesAccountId()).param("date", date).param("cursor", cursor)
                .param("limit", limit).query(Row.class).list();
    }
}
