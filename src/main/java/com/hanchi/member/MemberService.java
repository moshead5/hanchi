package com.hanchi.member;

import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class MemberService {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public MemberService(MemberRepository memberRepository, PasswordEncoder passwordEncoder, Clock clock) {
        this.memberRepository = memberRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    public MyInfoResponse getMyInfo(Long memberId) {
        return memberRepository.findById(memberId)
                .map(MyInfoResponse::from)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    }

    /** 잠그기 전에 발급한 Access Token은 만료될 때까지 살아 있으므로, 돈이나 설정을 바꾸기 전에 DB의 상태를 확인한다. */
    public void requireActive(Long memberId) {
        MemberStatus status = memberRepository.findStatus(memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        if (status == MemberStatus.LOCKED) {
            throw new BusinessException(ErrorCode.MEMBER_LOCKED);
        }
    }

    /** 로그인한 회원이 민감한 설정을 바꿀 때 본인인지 다시 확인한다. */
    public boolean matchesPassword(Long memberId, String rawPassword) {
        return memberRepository.findById(memberId)
                .map(member -> passwordEncoder.matches(rawPassword, member.getPasswordHash()))
                .orElse(false);
    }

    /** BCrypt 계산 동안 DB 커넥션을 잡지 않도록 메서드 전체를 트랜잭션으로 묶지 않는다. */
    public SignUpResponse signUp(SignUpRequest request) {
        if (memberRepository.existsByEmail(Member.normalizeEmail(request.email()))) {
            throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
        }
        Member member = Member.signUp(
                request.email(), passwordEncoder.encode(request.password()), request.name(), LocalDateTime.now(clock));
        try {
            return SignUpResponse.from(memberRepository.saveAndFlush(member));
        } catch (DataIntegrityViolationException e) {
            // 위 검사를 동시에 통과한 요청은 유니크 제약이 막는다.
            throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
        }
    }
}
