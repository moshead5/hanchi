package com.hanchi;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** 배포된 DB처럼 거래가 이미 있는 상태에서 V8을 적용한다. */
class TransactionNameMigrationTest extends IntegrationTest {

    @Test
    @DisplayName("이름을 저장하기 전의 거래에는 회원 이름을 채우고, 시스템 계좌는 비워 둔다")
    void fillNames() {
        DriverManagerDataSource root = new DriverManagerDataSource(
                MYSQL.getJdbcUrl(), "root", MYSQL.getPassword());
        JdbcClient.create(root).sql("create database before_names").update();
        DriverManagerDataSource database = new DriverManagerDataSource(
                MYSQL.getJdbcUrl().replace("/" + MYSQL.getDatabaseName(), "/before_names"),
                "root", MYSQL.getPassword());
        JdbcClient old = JdbcClient.create(database);

        Flyway.configure().dataSource(database).target("7").load().migrate();
        old.sql("""
                insert into member (id, email, password_hash, name, role, status, created_at) values
                    (1, 'a@example.com', 'x', '김한치', 'USER', 'ACTIVE', now()),
                    (2, 'b@example.com', 'x', '홍길동', 'USER', 'ACTIVE', now())""").update();
        old.sql("""
                insert into account (id, member_id, account_no, type, status, balance, daily_limit, created_at) values
                    (101, 1, '900000000001', 'USER', 'ACTIVE', 0, 0, now()),
                    (102, 2, '900000000002', 'USER', 'ACTIVE', 0, 0, now())""").update();
        old.sql("""
                insert into ledger_transaction
                    (tx_no, type, from_account_id, to_account_id, amount, fee, business_date, created_at)
                select 'CHARGE', 'CHARGE', id, 101, 1, 0, curdate(), now() from account where type = 'SYSTEM_CASH'
                union all select 'TRANSFER', 'TRANSFER', 101, 102, 1, 500, curdate(), now()""").update();

        Flyway.configure().dataSource(database).load().migrate();

        assertThat(old.sql("select concat_ws(' ', tx_no, ifnull(from_name, '-'), ifnull(to_name, '-'), amount, fee) "
                + "from ledger_transaction order by id").query(String.class).list())
                .isEqualTo(List.of("CHARGE - 김한치 1 0", "TRANSFER 김한치 홍길동 1 500"));
    }
}
