package com.hanchi.auth;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /** 살아 있는 토큰일 때만 폐기한다. 같은 토큰이 동시에 들어와도 한 요청만 1을 받는다. */
    @Modifying(clearAutomatically = true)
    @Query("""
            update RefreshToken t set t.revokedAt = :now
            where t.tokenHash = :tokenHash and t.revokedAt is null and t.expiresAt > :now""")
    int revokeIfActive(String tokenHash, LocalDateTime now);

    @Modifying(clearAutomatically = true)
    @Query("""
            update RefreshToken t set t.revokedAt = :now
            where t.tokenHash = :tokenHash and t.memberId = :memberId and t.revokedAt is null""")
    int revokeOwned(String tokenHash, Long memberId, LocalDateTime now);

    /**
     * 폐기 표시 대신 지운다. 표시만 남기면 다른 기기가 예전 토큰을 보낼 때 탈취로 보고 새로 발급한 토큰까지 폐기한다.
     */
    @Modifying(clearAutomatically = true)
    @Query("delete from RefreshToken t where t.memberId = :memberId")
    void deleteAll(Long memberId);

    @Modifying(clearAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now where t.memberId = :memberId and t.revokedAt is null")
    int revokeAll(Long memberId, LocalDateTime now);
}
