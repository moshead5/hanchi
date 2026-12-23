package com.hanchi.member;

import java.time.Clock;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** 관리자가 한 명도 없을 때만 환경 변수의 정보로 첫 관리자를 만든다. */
@Component
class AdminInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminInitializer.class);
    private static final String ADMIN_NAME = "관리자";

    private final AdminProperties properties;
    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    AdminInitializer(AdminProperties properties, MemberRepository memberRepository,
            PasswordEncoder passwordEncoder, Clock clock) {
        this.properties = properties;
        this.memberRepository = memberRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isConfigured() || memberRepository.existsByRole(MemberRole.ADMIN)) {
            return;
        }
        if (memberRepository.existsByEmail(Member.normalizeEmail(properties.email()))) {
            // 누군가 먼저 가입한 이메일일 수 있으므로 기존 회원을 관리자로 올리지 않는다.
            log.warn("ADMIN_EMAIL로 이미 가입한 회원이 있어 관리자를 만들지 않았습니다.");
            return;
        }
        Member admin = memberRepository.save(Member.admin(properties.email(),
                passwordEncoder.encode(properties.password()), ADMIN_NAME, LocalDateTime.now(clock)));
        log.info("첫 관리자를 만들었습니다. memberId={}", admin.getId());
    }
}
