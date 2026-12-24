package com.hanchi.member;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface MemberRepository extends JpaRepository<Member, Long> {

    boolean existsByEmail(String email);

    boolean existsByRole(MemberRole role);

    /** 회원 한 명의 요청을 차례로 처리해야 할 때 쓴다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Member m where m.id = :id")
    Optional<Member> findByIdForUpdate(Long id);

    @Query("select m.status from Member m where m.id = :id")
    Optional<MemberStatus> findStatus(Long id);

    @Query("select m.name from Member m where m.id = :id")
    Optional<String> findName(Long id);

    Optional<Member> findByEmail(String email);

    @Query("select m.id from Member m where m.email in :emails order by m.id")
    List<Long> findIdsByEmailIn(Collection<String> emails);
}
