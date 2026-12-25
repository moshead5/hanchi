package com.hanchi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SchemaTest extends IntegrationTest {

    @Test
    @DisplayName("기획서의 테이블 11개와 감사 로그, 예약 송금, 결제 테이블이 만들어진다")
    void tables() {
        assertThat(jdbc.sql("""
                select table_name from information_schema.tables
                where table_schema = database() and table_name <> 'flyway_schema_history'
                  and table_name not like 'BATCH%'""")
                .query(String.class).list())
                .containsExactlyInAnyOrder("member", "refresh_token", "account", "ledger_transaction",
                        "ledger_entry", "idempotency_key", "outbox_event", "notification", "daily_settlement",
                        "account_daily_balance", "reconciliation_diff", "admin_audit_log",
                        "scheduled_transfer", "scheduled_transfer_run",
                        "payment_card", "merchant", "payment", "payment_refund", "merchant_payout");
    }

    @Test
    @DisplayName("시스템 계좌는 잔액 없이 하나씩 있다")
    void systemAccounts() {
        assertThat(jdbc.sql("select type from account where member_id is null and balance is null and type <> 'SYSTEM_SALES'")
                .query(String.class).list())
                .containsExactlyInAnyOrder("SYSTEM_CASH", "SYSTEM_FEE");
    }

    @Test
    @DisplayName("시스템 계좌에 잔액을 넣으면 DB가 막는다")
    void systemAccountBalanceRejected() {
        assertThatThrownBy(() -> jdbc.sql("update account set balance = 0 where type = 'SYSTEM_FEE'").update())
                .hasMessageContaining("ck_account_owner");
    }

    @Test
    @DisplayName("커넥션의 격리 수준은 READ COMMITTED다")
    void isolation() {
        assertThat(jdbc.sql("select @@transaction_isolation").query(String.class).single())
                .isEqualTo("READ-COMMITTED");
    }
}
