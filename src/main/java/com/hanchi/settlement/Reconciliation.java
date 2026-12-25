package com.hanchi.settlement;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 원장과 잔액을 4가지로 대조해 다른 것을 기록하고, 그날의 합계와 함께 정산을 끝낸다. (기획서 4.5) */
@Component
class Reconciliation {

    private final JdbcClient jdbc;

    Reconciliation(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 조치하지 않은 기록은 지우고 다시 찾는다. 이미 조치한 것과 똑같은 불일치는 다시 올리지 않는다. */
    void check(LocalDate date) {
        Long settlementId = jdbc.sql("select id from daily_settlement where business_date = ?")
                .param(date).query(Long.class).single();
        jdbc.sql("delete from reconciliation_diff where settlement_id = ? and resolved_at is null")
                .param(settlementId).update();

        // 분개가 통째로 빠지면 차변과 대변이 모두 0이라 같아 보이므로 거래 금액과도 비교한다.
        insert(settlementId, date, """
                select :settlementId, 'V1', null, t.id, t.amount + t.fee, if(t.debit <> t.amount + t.fee, t.debit, t.credit)
                from (select t.id, t.amount, t.fee, coalesce(sum(if(e.side = 'DEBIT', e.amount, 0)), 0) as debit,
                             coalesce(sum(if(e.side = 'CREDIT', e.amount, 0)), 0) as credit
                      from ledger_transaction t left join ledger_entry e on e.transaction_id = t.id
                      where t.business_date = :date group by t.id, t.amount, t.fee) t
                where t.debit <> t.amount + t.fee or t.credit <> t.amount + t.fee""");
        insert(settlementId, date, """
                select :settlementId, 'V2', b.account_id, null, b.closing, e.balance_after
                from (select account_id, max(id) as last_id from ledger_entry
                      where business_date = :date group by account_id) l
                join ledger_entry e on e.id = l.last_id
                join account a on a.id = l.account_id and a.type = 'USER'
                join account_daily_balance b on b.business_date = :date and b.account_id = l.account_id
                where b.closing <> e.balance_after""");
        // 거래가 계속 들어오므로 두 잔액을 한 쿼리로 읽어 같은 시점끼리 비교한다.
        insert(settlementId, date, """
                select :settlementId, 'V3', a.id, null, a.expected, a.balance
                from (select id, balance, coalesce((select e.balance_after from ledger_entry e
                          where e.account_id = account.id order by e.id desc limit 1), 0) as expected
                      from account where type = 'USER') a
                where a.balance <> a.expected""");
        insert(settlementId, date, """
                select :settlementId, 'V4', null, null, t.owed, t.cash
                from (select coalesce(sum(if(a.type = 'SYSTEM_CASH', b.closing, 0)), 0) as cash,
                             coalesce(sum(if(a.type <> 'SYSTEM_CASH', b.closing, 0)), 0) as owed
                      from account_daily_balance b join account a on a.id = b.account_id
                      where b.business_date = :date) t
                where t.cash <> t.owed""");

        jdbc.sql("""
                delete d from reconciliation_diff d join reconciliation_diff r
                    on r.settlement_id = d.settlement_id and r.check_type = d.check_type
                    and r.account_id <=> d.account_id and r.transaction_id <=> d.transaction_id
                    and r.expected = d.expected and r.actual = d.actual and r.resolved_at is not null
                where d.settlement_id = ? and d.resolved_at is null""").param(settlementId).update();
    }

    private void insert(Long settlementId, LocalDate date, String select) {
        var statement = jdbc.sql("""
                insert into reconciliation_diff
                    (settlement_id, check_type, account_id, transaction_id, expected, actual)
                """ + select).param("settlementId", settlementId);
        (select.contains(":date") ? statement.param("date", date) : statement).update();
    }

    void finish(LocalDate date, LocalDateTime now) {
        jdbc.sql("""
                update daily_settlement s
                join (select coalesce(sum(if(type = 'CHARGE', amount, 0)), 0) as charge_amount,
                             count(if(type = 'TRANSFER', 1, null)) as transfer_count,
                             coalesce(sum(if(type = 'TRANSFER', amount, 0)), 0) as transfer_amount,
                             coalesce(sum(if(type = 'REVERSAL', amount, 0)), 0) as reversal_amount,
                             coalesce(sum(if(type = 'PAYMENT', amount, 0)), 0) as payment_amount,
                             coalesce(sum(if(type = 'REFUND', amount, 0)), 0) as refund_amount,
                             coalesce(sum(if(type = 'PAYOUT', amount, 0)), 0) as payout_amount,
                             coalesce(sum(if(type = 'REVERSAL', -fee, fee)), 0) as fee_amount
                      from ledger_transaction where business_date = :date) t
                join (select coalesce(sum(if(side = 'DEBIT', amount, 0)), 0) as debit_total,
                             coalesce(sum(if(side = 'CREDIT', amount, 0)), 0) as credit_total
                      from ledger_entry where business_date = :date) e
                set s.charge_amount = t.charge_amount, s.transfer_count = t.transfer_count,
                    s.transfer_amount = t.transfer_amount, s.reversal_amount = t.reversal_amount,
                    s.payment_amount = t.payment_amount, s.refund_amount = t.refund_amount,
                    s.payout_amount = t.payout_amount,
                    s.fee_amount = t.fee_amount, s.debit_total = e.debit_total, s.credit_total = e.credit_total,
                    s.status = if(exists (select 1 from reconciliation_diff d
                                          where d.settlement_id = s.id and d.resolved_at is null),
                                  'MISMATCH', 'COMPLETED'),
                    s.finished_at = :now
                where s.business_date = :date""").param("date", date).param("now", now).update();
    }
}
