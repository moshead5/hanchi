package com.hanchi.demo;

import com.hanchi.member.Member;
import com.hanchi.member.MemberRepository;
import com.hanchi.member.MemberRole;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** 화면을 채우려고 만든 테스트 회원을 찾는다. */
@Component
public class DemoMembers {

    private static final List<String> EMAILS = IntStream.rangeClosed(1, DemoDataInitializer.NAMES.size())
            .mapToObj(DemoDataInitializer::email)
            .toList();

    private final DemoDataProperties properties;
    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;

    DemoMembers(DemoDataProperties properties, MemberRepository memberRepository, PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.memberRepository = memberRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /** 체험 관리자에게 보여도 되는 회원. DEMO_PASSWORD가 없으면 남이 같은 이메일로 가입했을 수 있어 비워 둔다. */
    public List<Long> ids() {
        return properties.isConfigured() ? memberRepository.findIdsByEmailIn(EMAILS) : List.of();
    }

    /**
     * 비밀번호가 바뀌었거나 잠긴 회원을 건너뛴, 지금 로그인할 수 있는 회원. 번호가 작은 순서다.
     * 비밀번호 확인이 느리므로 필요한 만큼만 꺼내 쓴다.
     */
    Stream<Member> usable() {
        if (!properties.isConfigured()) {
            return Stream.empty();
        }
        return EMAILS.stream()
                .flatMap(email -> memberRepository.findByEmail(email).stream())
                .filter(member -> member.getRole() == MemberRole.USER && !member.isLocked())
                .filter(member -> passwordEncoder.matches(properties.password(), member.getPasswordHash()));
    }

    String password() {
        return properties.password();
    }
}
