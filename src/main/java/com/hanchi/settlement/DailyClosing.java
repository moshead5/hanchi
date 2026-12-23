package com.hanchi.settlement;

import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 전날 마감 잔액에 그날의 분개를 더해 계좌별 마감 잔액을 만든다. account.balance는 쓰지 않는다. */
@Component
class DailyClosing {

    /** 그날까지 만든 계좌. 시스템 계좌는 만든 시각과 상관없이 항상 넣는다. */
    static final String TARGET_ACCOUNTS = "(created_at < :nextDate or type <> 'USER')";

    private final JdbcClient jdbc;

    DailyClosing(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 같은 계좌를 다시 계산해도 결과가 같도록 지우고 새로 넣는다.
     * @param accountIds 작은 순서로 빠짐없이 이어진 대상 계좌
     */
    void close(LocalDate date, List<Long> accountIds) {
        Long first = accountIds.getFirst();
        Long last = accountIds.getLast();
        jdbc.sql("""
                delete from account_daily_balance
                where business_date = :date and account_id between :first and :last""")
                .param("date", date).param("first", first).param("last", last).update();
        // 회원과 수수료 계좌는 대변에서 늘고, 현금 계좌는 차변에서 는다.
        jdbc.sql("""
                insert into account_daily_balance
                    (business_date, account_id, opening, debit_total, credit_total, closing)
                select :date, a.id, coalesce(p.closing, 0), coalesce(e.debit, 0), coalesce(e.credit, 0),
                    coalesce(p.closing, 0) + if(a.type = 'SYSTEM_CASH', 1, -1)
                        * (coalesce(e.debit, 0) - coalesce(e.credit, 0))
                from account a
                left join account_daily_balance p on p.business_date = :previousDate and p.account_id = a.id
                left join (
                    select account_id, sum(if(side = 'DEBIT', amount, 0)) as debit,
                           sum(if(side = 'CREDIT', amount, 0)) as credit
                    from ledger_entry where business_date = :date and account_id between :first and :last
                    group by account_id) e on e.account_id = a.id
                where a.id between :first and :last and\s""" + TARGET_ACCOUNTS + " order by a.id")
                .param("date", date).param("previousDate", date.minusDays(1)).param("nextDate", date.plusDays(1))
                .param("first", first).param("last", last).update();
    }
}
