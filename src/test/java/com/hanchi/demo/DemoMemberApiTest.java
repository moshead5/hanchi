package com.hanchi.demo;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.IntegrationTest;
import com.hanchi.member.MemberRepository;
import com.hanchi.member.MemberService;
import com.hanchi.member.MemberStatus;
import com.hanchi.member.SignUpRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;

/** DB를 함께 쓰는 DemoDataInitializerTest가 테스트 회원이 없는 상태를 확인하므로, 여기서 바꾼 것은 되돌린다. */
@Transactional
class DemoMemberApiTest extends IntegrationTest {

    private static final String PASSWORD = "demo-passw0rd";

    @Autowired
    MemberService memberService;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("테스트 회원의 비밀번호는 관리자만 받을 수 있다")
    void adminOnly() throws Exception {
        mvc.perform(get(DemoMemberController.PATH)).andExpect(status().isUnauthorized());
        mvc.perform(get(DemoMemberController.PATH)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("DEMO_PASSWORD가 없으면 아무것도 주지 않는다")
    void notConfigured() throws Exception {
        mvc.perform(post(TrialController.PATH).contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"USER\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRIAL_NOT_READY"));
        mvc.perform(get(DemoMemberController.PATH)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("비밀번호가 바뀌었거나 잠긴 회원은 건너뛰고 로그인할 수 있는 회원을 준다")
    void firstUsable() throws Exception {
        find().andExpect(status().isNoContent());

        prepare(1);
        prepare(2);
        prepare(3);
        find().andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(DemoDataInitializer.email(1)))
                .andExpect(jsonPath("$.password").value(PASSWORD));

        memberRepository.findByEmail(DemoDataInitializer.email(1)).orElseThrow()
                .changePassword(passwordEncoder.encode("changed-passw0rd"));
        find().andExpect(jsonPath("$.email").value(DemoDataInitializer.email(2)));

        memberRepository.findByEmail(DemoDataInitializer.email(2)).orElseThrow()
                .changeStatus(MemberStatus.LOCKED);
        find().andExpect(jsonPath("$.email").value(DemoDataInitializer.email(3)));
    }

    /** DemoDataInitializerTest가 먼저 실행됐으면 회원이 이미 있으므로 비밀번호만 맞춘다. */
    private void prepare(int number) {
        String email = DemoDataInitializer.email(number);
        memberRepository.findByEmail(email).ifPresentOrElse(
                member -> member.changePassword(passwordEncoder.encode(PASSWORD)),
                () -> memberService.signUp(new SignUpRequest(email, PASSWORD, "김한치")));
    }

    /** 공용 설정에는 DEMO_PASSWORD가 없으므로, 비밀번호를 넣은 컨트롤러를 따로 만들어 부른다. */
    private ResultActions find() throws Exception {
        MockMvc configured = MockMvcBuilders.standaloneSetup(new DemoMemberController(
                new DemoMembers(new DemoDataProperties(PASSWORD), memberRepository, passwordEncoder))).build();
        return configured.perform(get(DemoMemberController.PATH));
    }
}
