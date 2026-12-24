package com.hanchi.demo;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.http.ResponseEntity;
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

    private final DemoMembers demoMembers;

    DemoMemberController(DemoMembers demoMembers) {
        this.demoMembers = demoMembers;
    }

    /** 지금 로그인할 수 있는 첫 회원을 준다. 없으면 204. */
    @GetMapping(PATH)
    public ResponseEntity<DemoMemberResponse> find() {
        return demoMembers.usable()
                .findFirst()
                .map(member -> ResponseEntity.ok(new DemoMemberResponse(member.getEmail(), demoMembers.password())))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
