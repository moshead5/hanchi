package com.hanchi.demo;

import com.hanchi.member.MemberRepository;
import com.hanchi.member.MemberRole;
import io.swagger.v3.oas.annotations.Hidden;
import java.util.stream.IntStream;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자의 API 문서 화면이 테스트 회원 로그인 칸을 미리 채우는 데 쓴다. 비밀번호를 주므로 문서 목록에는 넣지 않는다.
 * 관리자 권한은 SecurityConfig가 /api/v1/admin 경로 전체에서 검사한다.
 */
@Hidden
@RestController
public class DemoMemberController {

    static final String PATH = "/api/v1/admin/demo-member";

    private final DemoDataProperties properties;
    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;

    DemoMemberController(DemoDataProperties properties, MemberRepository memberRepository,
            PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.memberRepository = memberRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /** 비밀번호가 바뀌었거나 잠긴 회원은 건너뛰고, 지금 로그인할 수 있는 첫 회원을 준다. 없으면 204. */
    @GetMapping(PATH)
    public ResponseEntity<DemoMemberResponse> find() {
        if (!properties.isConfigured()) {
            return ResponseEntity.noContent().build();
        }
        return IntStream.rangeClosed(1, DemoDataInitializer.NAMES.size())
                .mapToObj(DemoDataInitializer::email)
                .flatMap(email -> memberRepository.findByEmail(email).stream())
                .filter(member -> member.getRole() == MemberRole.USER && !member.isLocked())
                .filter(member -> passwordEncoder.matches(properties.password(), member.getPasswordHash()))
                .findFirst()
                .map(member -> ResponseEntity.ok(new DemoMemberResponse(member.getEmail(), properties.password())))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
