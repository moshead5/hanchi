package com.hanchi.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hanchi.IntegrationTest;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

class AdminInitializerTest extends IntegrationTest {

    private static final String PASSWORD = "adminPassw0rd!";

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    MemberService memberService;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    Clock clock;

    private final String email = UUID.randomUUID() + "@example.com";

    @BeforeEach
    void removeAdmins() {
        jdbc.sql("update member set role = 'USER' where role = 'ADMIN'").update();
    }

    @Test
    @DisplayName("관리자가 없으면 만들고, 다시 켜거나 이메일을 바꿔도 더 만들지 않는다")
    void createOnce() {
        start(email);
        start(email);
        start("other-" + email);

        assertThat(jdbc.sql("select email from member where role = 'ADMIN'").query(String.class).list())
                .containsExactly(email);
        Member admin = memberRepository.findByEmail(email).orElseThrow();
        assertThat(passwordEncoder.matches(PASSWORD, admin.getPasswordHash())).isTrue();
    }

    @Test
    @DisplayName("이미 가입한 회원은 관리자로 올리지 않는다")
    void doNotPromoteExistingMember() {
        memberService.signUp(new SignUpRequest(email, "passw0rd!", "김한치"));
        start(email);
        assertThat(memberRepository.existsByRole(MemberRole.ADMIN)).isFalse();
    }

    @Test
    @DisplayName("이메일이 비어 있으면 만들지 않는다")
    void notConfigured() {
        start("");
        assertThat(memberRepository.existsByRole(MemberRole.ADMIN)).isFalse();
    }

    @Test
    @DisplayName("비밀번호가 규칙에 맞지 않으면 서버가 켜지지 않는다")
    void weakPassword() {
        assertThatThrownBy(() -> new AdminProperties(email, "1234")).hasMessageContaining("ADMIN_PASSWORD");
    }

    private void start(String adminEmail) {
        new AdminInitializer(new AdminProperties(adminEmail, PASSWORD), memberRepository, passwordEncoder, clock)
                .run(null);
    }
}
