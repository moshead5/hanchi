package com.hanchi.common.idempotency;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, Long> {

    Optional<IdempotencyKey> findByMemberIdAndIdemKey(Long memberId, String idemKey);

    /** 오래 잠그지 않도록 나눠서 지운다. */
    @Transactional
    @Modifying
    @Query(value = "delete from idempotency_key where created_at < :before limit :size", nativeQuery = true)
    int deleteOld(LocalDateTime before, int size);
}
