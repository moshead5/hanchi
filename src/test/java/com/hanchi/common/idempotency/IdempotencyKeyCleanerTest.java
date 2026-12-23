package com.hanchi.common.idempotency;

import static org.assertj.core.api.Assertions.assertThat;

import com.hanchi.MoneyTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class IdempotencyKeyCleanerTest extends MoneyTest {

    @Autowired
    IdempotencyKeyCleaner cleaner;

    @Test
    @DisplayName("7일이 지난 키만 지운다")
    void clean() {
        User user = user("김한치", 2_000_000);
        jdbc.sql("""
                update idempotency_key set created_at = created_at - interval 8 day
                where member_id = ? order by id limit 1""").param(user.id()).update();
        cleaner.clean();
        assertThat(jdbc.sql("select count(*) from idempotency_key where member_id = ?")
                .param(user.id()).query(Integer.class).single()).isEqualTo(1);
    }
}
