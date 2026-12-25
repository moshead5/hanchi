package com.hanchi.settlement;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 정산의 진행 상태와 결과. 계산은 {@link DailyClosing}과 {@link Reconciliation}이 한다. */
@Repository
public class SettlementRepository {

    private static final String RESULT_COLUMNS = """
            s.business_date, s.status, s.charge_amount, s.transfer_count, s.transfer_amount, s.reversal_amount,
            s.payment_amount, s.refund_amount, s.payout_amount, s.fee_amount, s.debit_total, s.credit_total,
            (select count(*) from reconciliation_diff d where d.settlement_id = s.id and d.resolved_at is null)
                as diff_count, s.started_at, s.finished_at""";

    private final JdbcClient jdbc;

    SettlementRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean exists() {
        return findLatest().isPresent();
    }

    /** 전날을 끝내야 다음 날을 시작하므로, 가장 최근 날짜가 지금까지 정산한 곳이다. */
    Optional<Settlement> findLatest() {
        return jdbc.sql("select business_date, status, attempt from daily_settlement order by business_date desc limit 1")
                .query(Settlement.class).optional();
    }

    Optional<Settlement> findForUpdate(LocalDate date) {
        return jdbc.sql("select business_date, status, attempt from daily_settlement where business_date = ? for update")
                .param(date).query(Settlement.class).optional();
    }

    Optional<SettlementStatus> findStatus(LocalDate date) {
        return jdbc.sql("select status from daily_settlement where business_date = ?")
                .param(date).query(SettlementStatus.class).optional();
    }

    Optional<LocalDate> findFirstLedgerDate() {
        return jdbc.sql("select business_date from ledger_transaction order by business_date limit 1")
                .query(LocalDate.class).optional();
    }

    void insertRunning(LocalDate date, LocalDateTime now) {
        jdbc.sql("""
                insert into daily_settlement (business_date, status, attempt, charge_amount, transfer_count,
                    transfer_amount, reversal_amount, fee_amount, debit_total, credit_total, started_at)
                values (?, 'RUNNING', 1, 0, 0, 0, 0, 0, 0, 0, ?)""").param(date).param(now).update();
    }

    void restart(LocalDate date, int attempt, LocalDateTime now) {
        jdbc.sql("""
                update daily_settlement set status = 'RUNNING', attempt = ?, started_at = ?, finished_at = null
                where business_date = ?""").param(attempt).param(now).param(date).update();
    }

    int failRunning(LocalDateTime now) {
        return jdbc.sql("update daily_settlement set status = 'FAILED', finished_at = ? where status = 'RUNNING'")
                .param(now).update();
    }

    List<SettlementResponse> findResults(LocalDate from, LocalDate to) {
        return jdbc.sql("select " + RESULT_COLUMNS + """
                \sfrom daily_settlement s where s.business_date between ? and ? order by s.business_date desc""")
                .param(from).param(to).query(SettlementRow.class).stream().map(SettlementResponse::from).toList();
    }

    Optional<SettlementResponse> findResult(LocalDate date) {
        return findResults(date, date).stream().findFirst();
    }

    /** 마감 잔액을 아직 계산하지 않았으면 모두 0이다. */
    ClosingTotals findClosingTotals(LocalDate date) {
        return jdbc.sql("""
                select count(if(a.type = 'USER', 1, null)) as account_count,
                       coalesce(sum(if(a.type = 'SYSTEM_CASH', b.closing, 0)), 0) as cash_balance,
                       coalesce(sum(if(a.type = 'USER', b.closing, 0)), 0) as member_balance,
                       coalesce(sum(if(a.type = 'SYSTEM_FEE', b.closing, 0)), 0) as fee_balance,
                       coalesce(sum(if(a.type = 'SYSTEM_SALES', b.closing, 0)), 0) as sales_balance
                from account_daily_balance b join account a on a.id = b.account_id
                where b.business_date = ?""").param(date).query(ClosingTotals.class).single();
    }

    List<DiffRow> findDiffs(LocalDate date) {
        return jdbc.sql("""
                select d.id, d.check_type, a.account_no, t.tx_no, d.expected, d.actual, d.resolution, d.resolved_at
                from reconciliation_diff d
                join daily_settlement s on s.id = d.settlement_id
                left join account a on a.id = d.account_id
                left join ledger_transaction t on t.id = d.transaction_id
                where s.business_date = ? order by d.check_type, d.id""").param(date).query(DiffRow.class).list();
    }

    boolean existsDiff(Long id) {
        return jdbc.sql("select id from reconciliation_diff where id = ?").param(id)
                .query(Long.class).optional().isPresent();
    }

    /** 이미 조치한 기록은 덮어쓰지 않는다. */
    boolean resolveDiff(Long id, String resolution, LocalDateTime now) {
        return jdbc.sql("""
                update reconciliation_diff set resolution = ?, resolved_at = ?
                where id = ? and resolved_at is null""").param(resolution).param(now).param(id).update() == 1;
    }

    record SettlementRow(LocalDate businessDate, SettlementStatus status, long chargeAmount, int transferCount,
            long transferAmount, long reversalAmount, long paymentAmount, long refundAmount, long payoutAmount, long feeAmount, long debitTotal, long creditTotal,
            int diffCount, LocalDateTime startedAt, LocalDateTime finishedAt) {
    }

    record ClosingTotals(int accountCount, long cashBalance, long memberBalance, long feeBalance, long salesBalance) {
    }

    record DiffRow(Long id, CheckType checkType, String accountNo, String txNo, long expected, long actual,
            String resolution, LocalDateTime resolvedAt) {
    }
}
