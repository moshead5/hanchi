package com.hanchi.benchmark;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;

/**
 * 락 방식만 다르고 나머지(한도 합산, 거래 1건, 분개 3건)는 똑같은 송금. 트랜잭션 안에서 호출한다.
 * 락 차이만 드러나도록 JPA와 멱등키를 빼고 JDBC로 작성했다. 낙관적 락은 JPA의 @Version이 실행하는 SQL과 같다.
 */
enum TransferStrategy {

    /** 작은 ID부터 SELECT ... FOR UPDATE로 잠그고 읽는다. 지금 서비스가 쓰는 방식이다. */
    PESSIMISTIC {
        @Override
        void transfer(JdbcTemplate jdbc, long fromId, long toId, long amount) {
            long lowerBalance = lockBalance(jdbc, Math.min(fromId, toId));
            long higherBalance = lockBalance(jdbc, Math.max(fromId, toId));
            long fromBalance = fromId < toId ? lowerBalance : higherBalance;
            long toBalance = fromId < toId ? higherBalance : lowerBalance;
            check(jdbc, fromId, fromBalance, amount);

            jdbc.update("update account set balance = ? where id = ?", fromBalance - amount - FEE, fromId);
            jdbc.update("update account set balance = ? where id = ?", toBalance + amount, toId);
            record(jdbc, fromId, toId, amount, fromBalance - amount - FEE, toBalance + amount);
        }

        private long lockBalance(JdbcTemplate jdbc, long id) {
            return jdbc.queryForObject("select balance from account where id = ? for update", Long.class, id);
        }
    },

    /** 잠그지 않고 읽은 뒤, 그사이 버전이 바뀌었으면 처음부터 다시 한다. */
    OPTIMISTIC {
        @Override
        void transfer(JdbcTemplate jdbc, long fromId, long toId, long amount) {
            Versioned from = read(jdbc, fromId);
            Versioned to = read(jdbc, toId);
            check(jdbc, fromId, from.balance(), amount);

            // UPDATE가 잡는 락의 순서까지 섞이면 데드락이 나므로 여기서도 작은 ID부터 바꾼다.
            Versioned newFrom = new Versioned(from.balance() - amount - FEE, from.version());
            Versioned newTo = new Versioned(to.balance() + amount, to.version());
            write(jdbc, Math.min(fromId, toId), fromId < toId ? newFrom : newTo);
            write(jdbc, Math.max(fromId, toId), fromId < toId ? newTo : newFrom);
            record(jdbc, fromId, toId, amount, newFrom.balance(), newTo.balance());
        }

        private Versioned read(JdbcTemplate jdbc, long id) {
            return jdbc.queryForObject("select balance, version from account where id = ?",
                    (rs, row) -> new Versioned(rs.getLong(1), rs.getLong(2)), id);
        }

        private void write(JdbcTemplate jdbc, long id, Versioned account) {
            int updated = jdbc.update("update account set balance = ?, version = version + 1 where id = ? and version = ?",
                    account.balance(), id, account.version());
            if (updated == 0) {
                throw new OptimisticLockingFailureException("account " + id);
            }
        }
    },

    /** 잔액 검사와 차감을 UPDATE 한 번으로 한다. 거래 후 잔액을 원장에 남기려면 다시 읽어야 한다. */
    CONDITIONAL {
        @Override
        void transfer(JdbcTemplate jdbc, long fromId, long toId, long amount) {
            if (fromId < toId) {
                withdraw(jdbc, fromId, amount + FEE);
                deposit(jdbc, toId, amount);
            } else {
                deposit(jdbc, toId, amount);
                withdraw(jdbc, fromId, amount + FEE);
            }
            long fromBalance = balance(jdbc, fromId);
            long toBalance = balance(jdbc, toId);
            // 한도는 UPDATE로 행을 잠근 뒤에 합산해야 동시 송금이 함께 통과하지 않는다.
            checkLimit(jdbc, fromId, amount);
            record(jdbc, fromId, toId, amount, fromBalance, toBalance);
        }

        private void withdraw(JdbcTemplate jdbc, long id, long amount) {
            int updated = jdbc.update("update account set balance = balance - ? where id = ? and balance >= ?",
                    amount, id, amount);
            if (updated == 0) {
                throw new IllegalStateException("insufficient balance: " + id);
            }
        }

        private void deposit(JdbcTemplate jdbc, long id, long amount) {
            jdbc.update("update account set balance = balance + ? where id = ?", amount, id);
        }

        private long balance(JdbcTemplate jdbc, long id) {
            return jdbc.queryForObject("select balance from account where id = ?", Long.class, id);
        }
    };

    static final long FEE = 500;
    private static final long SYSTEM_FEE_ID = 2;

    abstract void transfer(JdbcTemplate jdbc, long fromId, long toId, long amount);

    private static void check(JdbcTemplate jdbc, long fromId, long balance, long amount) {
        if (balance < amount + FEE) {
            throw new IllegalStateException("insufficient balance: " + fromId);
        }
        checkLimit(jdbc, fromId, amount);
    }

    private static void checkLimit(JdbcTemplate jdbc, long fromId, long amount) {
        long limit = jdbc.queryForObject("select daily_limit from account where id = ?", Long.class, fromId);
        long used = jdbc.queryForObject("""
                select coalesce(sum(amount), 0) from ledger_transaction
                where from_account_id = ? and business_date = ? and type = 'TRANSFER'""",
                Long.class, fromId, LocalDate.now());
        if (used + amount > limit) {
            throw new IllegalStateException("daily limit exceeded: " + fromId);
        }
    }

    private static void record(
            JdbcTemplate jdbc, long fromId, long toId, long amount, long fromBalance, long toBalance) {
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    insert into ledger_transaction
                        (tx_no, type, from_account_id, to_account_id, amount, fee, business_date, created_at)
                    values (?, 'TRANSFER', ?, ?, ?, ?, ?, ?)""", Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, UUID.randomUUID().toString().replace("-", "").substring(0, 26));
            statement.setLong(2, fromId);
            statement.setLong(3, toId);
            statement.setLong(4, amount);
            statement.setLong(5, FEE);
            statement.setObject(6, today);
            statement.setObject(7, now);
            return statement;
        }, key);
        long transactionId = key.getKey().longValue();
        jdbc.update("""
                insert into ledger_entry
                    (transaction_id, account_id, side, amount, balance_after, business_date, created_at)
                values (?, ?, 'DEBIT', ?, ?, ?, ?), (?, ?, 'CREDIT', ?, ?, ?, ?), (?, ?, 'CREDIT', ?, null, ?, ?)""",
                transactionId, fromId, amount + FEE, fromBalance, today, now,
                transactionId, toId, amount, toBalance, today, now,
                transactionId, SYSTEM_FEE_ID, FEE, today, now);
    }

    private record Versioned(long balance, long version) {
    }
}
