package com.hanchi.admin;

import com.hanchi.member.Member;
import com.hanchi.member.MemberStatus;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface MemberQueryRepository extends Repository<Member, Long> {

    /** like와 달리 locate는 검색어의 %와 _를 글자 그대로 찾는다. 빈 검색어는 모두 찾는다. */
    @Query("""
            select new com.hanchi.admin.MemberRow(
                m.id, m.email, m.name, m.role, m.status, count(a.id), coalesce(sum(a.balance), 0), m.createdAt)
            from Member m
            left join Account a on a.memberId = m.id
            where m.id < :cursor and (:everyone = true or m.id in :visibleIds) and m.status in :statuses
              and (locate(:keyword, m.name) > 0 or locate(lower(:keyword), m.email) > 0)
            group by m.id, m.email, m.name, m.role, m.status, m.createdAt
            order by m.id desc""")
    List<MemberRow> findPage(String keyword, Collection<MemberStatus> statuses, boolean everyone,
            Collection<Long> visibleIds, long cursor, Limit limit);
}
