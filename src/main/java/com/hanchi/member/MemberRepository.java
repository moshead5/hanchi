package com.hanchi.member;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberRepository extends JpaRepository<Member, Long> {

    boolean existsByEmail(String email);

    boolean existsByRole(MemberRole role);

    Optional<Member> findByEmail(String email);
}
